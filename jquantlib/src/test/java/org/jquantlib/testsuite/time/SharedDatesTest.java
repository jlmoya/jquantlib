/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.time;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodSignature;
import java.lang.classfile.Opcode;
import java.lang.classfile.Signature;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.reflect.AccessFlag;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.jquantlib.time.Date;
import org.junit.Test;

/**
 * Reads the classes of the library and finds the places where a date is shared: public methods that return a field with a
 * date, or with a list or an array of dates, and public methods and constructors that keep one that they are given. A
 * date is a value in C++; here it can be changed, so these places need a copy ({@link org.jquantlib.time.Dates}).
 * <p>
 * It sees a field that is returned and an argument that is stored directly, through a local variable, as an element of a
 * list or an array, or in a shallow copy of these. What takes a longer way is left to the tests that use
 * {@link org.jquantlib.testsuite.util.DateCopies}.
 */
public class SharedDatesTest {

    private static final String ARGUMENT = "its argument";
    private static final String DATE = "Lorg/jquantlib/time/Date;";
    private static final Set<String> ELEMENT = Set.of("get", "getFirst", "getLast", "first", "last", "firstKey",
            "lastKey");
    private static final Set<String> SAME_DATES = Set.of("<init>", "copyOf", "of", "asList", "unmodifiableList",
            "unmodifiableSet", "unmodifiableMap", "keySet");

    /** Places that share a date and may. */
    private static final Set<String> ALLOWED = Set.of(
            // the engines of the Gaussian short-rate model only read the list
            "Gsr.<init> keeps its argument in volstepdates_");

    private final Map<String, Boolean> fields = new HashMap<>();
    private final Map<String, String> parents = new HashMap<>();
    private final Set<String> shared = new TreeSet<>();
    private int methods = 0;

    @Test
    public void nobodySharesADate() throws IOException, URISyntaxException {
        final Path root = Path.of(Date.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        final List<ClassModel> classes = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (final Path p : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                classes.add(ClassFile.of().parse(p));
            }
        }
        for (final ClassModel c : classes) {
            c.superclass().ifPresent(s -> parents.put(c.thisClass().asInternalName(), s.asInternalName()));
            for (final FieldModel f : c.fields()) {
                fields.put(c.thisClass().asInternalName() + "." + f.fieldName().stringValue(),
                        holdsDates(f.findAttribute(Attributes.signature()).map(s -> s.asTypeSignature())
                                .orElseGet(() -> Signature.of(f.fieldTypeSymbol()))));
            }
        }
        for (final ClassModel c : classes) {
            if (isPublic(c)) {
                for (final MethodModel m : c.methods()) {
                    if ((m.flags().has(AccessFlag.PUBLIC) || m.flags().has(AccessFlag.PROTECTED))
                            && !m.flags().has(AccessFlag.SYNTHETIC) && m.code().isPresent()) {
                        new Reader(c, m).read();
                        methods++;
                    }
                }
            }
        }
        assertTrue(methods + " methods were read", methods > 10000);
        shared.removeAll(ALLOWED);
        assertEquals(shared.size() + " places share a date", "", String.join("\n", shared));
    }

    /** A class inside of others is public if they all are. */
    private static boolean isPublic(final ClassModel c) {
        final String name = c.thisClass().asInternalName();
        return c.flags().has(AccessFlag.PUBLIC) && c.findAttribute(Attributes.innerClasses())
                .map(all -> all.classes().stream().allMatch(inner -> {
                    final String s = inner.innerClass().asInternalName();
                    return !(s.equals(name) || name.startsWith(s + "$")) || inner.has(AccessFlag.PUBLIC);
                })).orElse(true);
    }

    /** A field may be the one of a class above. */
    private boolean isFieldWithDates(final FieldInstruction field) {
        for (String c = field.owner().asInternalName(); c != null; c = parents.get(c)) {
            final Boolean dates = fields.get(c + "." + field.name().stringValue());
            if (dates != null) {
                return dates;
            }
        }
        return false;
    }

    private static boolean holdsDates(final Signature s) {
        return switch (s) {
        case final Signature.ArrayTypeSig array -> holdsDates(array.componentSignature());
        case final Signature.ClassTypeSig type -> type.signatureString().equals(DATE)
                || type.className().startsWith("java/util/") && !type.className().contains("/function/")
                        && type.typeArgs().stream().anyMatch(a -> a instanceof final Signature.TypeArg.Bounded b
                                && holdsDates(b.boundType()));
        default -> false;
        };
    }

    private final class Reader {

        private final String name;
        private final String owner;
        private final MethodModel method;
        private final List<Instruction> code = new ArrayList<>();
        private final Map<Label, Integer> labels = new HashMap<>();
        /** The local variables with dates that belong to somebody else, or with a field of this object. */
        private final Map<Integer, String> dates = new HashMap<>();
        private final Map<Integer, String> stored = new HashMap<>();
        private final boolean returnsDates;

        private Reader(final ClassModel c, final MethodModel m) {
            owner = c.thisClass().asInternalName();
            name = owner.substring(owner.lastIndexOf('/') + 1) + "." + m.methodName().stringValue();
            method = m;
            for (final CodeElement e : m.code().orElseThrow()) {
                if (e instanceof final LabelTarget label) {
                    labels.put(label.label(), code.size());
                } else if (e instanceof final Instruction instruction) {
                    code.add(instruction);
                }
            }
            final MethodSignature signature = m.findAttribute(Attributes.signature())
                    .map(s -> s.asMethodSignature()).orElseGet(() -> MethodSignature.of(m.methodTypeSymbol()));
            int slot = m.flags().has(AccessFlag.STATIC) ? 0 : 1;
            // an inner class has arguments that its signature does not show
            if (signature.arguments().size() == m.methodTypeSymbol().parameterCount()) {
                for (final Signature s : signature.arguments()) {
                    if (holdsDates(s)) {
                        dates.put(slot, ARGUMENT);
                    }
                    slot += s.signatureString().equals("J") || s.signatureString().equals("D") ? 2 : 1;
                }
            }
            returnsDates = holdsDates(signature.result());
        }

        private void read() {
            for (int i = 0; i < code.size(); ++i) {
                switch (code.get(i)) {
                case final StoreInstruction store -> {
                    dates.remove(store.slot());
                    if (stored.containsKey(i)) {
                        dates.put(store.slot(), stored.get(i));
                    }
                }
                case final FieldInstruction get when get.opcode() == Opcode.GETFIELD && isFieldWithDates(get) ->
                        follow(get.name().stringValue(), i + 1);
                case final LoadInstruction load when dates.containsKey(load.slot()) ->
                        follow(dates.get(load.slot()), i + 1);
                default -> { }
                }
            }
        }

        private void follow(final String what, final int from) {
            final int end = end(from);
            if (end < 0) {
                return;
            }
            switch (code.get(end)) {
            case final StoreInstruction store -> stored.put(end, what);
            case final FieldInstruction put when put.opcode() == Opcode.PUTFIELD && what.equals(ARGUMENT) ->
                    shared.add(name + " keeps " + what + " in " + put.name().stringValue());
            case final ReturnInstruction r when r.opcode() == Opcode.ARETURN && returnsDates ->
                    shared.add(name + " returns " + what);
            default -> { }
            }
        }

        /** Where the dates go which are on the stack before instruction {@code i}, or -1. */
        private int end(final int i) {
            int at = i;
            int above = 0; // values on the stack above the dates: the index of an element
            for (int steps = 0; steps < 20 && at < code.size(); ++steps) {
                final Instruction next = code.get(at++);
                final int depth = above;
                switch (next) {
                case final BranchInstruction jump when jump.opcode() == Opcode.GOTO || jump.opcode() == Opcode.GOTO_W ->
                        at = labels.get(jump.target());
                case final TypeCheckInstruction cast -> { }
                case final LoadInstruction load -> above = depth + 1;
                case final ConstantInstruction constant -> above = depth + 1;
                case final OperatorInstruction operator when operator.opcode() == Opcode.ARRAYLENGTH && depth > 0 -> { }
                case final OperatorInstruction operator when depth > 1 -> above = depth - 1;
                case final ArrayLoadInstruction load when depth == 1 -> above = 0;
                case final InvokeInstruction call when call.owner().asInternalName().startsWith("java/util/")
                        && call.name().equalsString("size") && depth > 0 -> { }
                case final InvokeInstruction call when depth == call.typeSymbol().parameterCount()
                        && isElement(call) -> above = 0;
                case final InvokeInstruction call when isShallowCopy(call)
                        && depth <= call.typeSymbol().parameterCount() -> above = 0;
                case final FieldInstruction get when get.opcode() == Opcode.GETFIELD && depth > 0 -> { }
                default -> {
                    return depth == 0 ? at - 1 : -1;
                }
                }
            }
            return -1;
        }

        private static boolean isElement(final InvokeInstruction call) {
            return call.owner().asInternalName().startsWith("java/util/") && ELEMENT.contains(call.name().stringValue());
        }

        private static boolean isShallowCopy(final InvokeInstruction call) {
            return call.owner().asInternalName().startsWith("java/util/") && SAME_DATES.contains(call.name().stringValue())
                    || call.owner().asInternalName().startsWith("[") && call.name().equalsString("clone");
        }
    }
}
