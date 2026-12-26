import java.io.PrintWriter;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LineNumber;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Records, for every place in the tests where two doubles are compared, how far apart they were and how far apart they
 * may be. One unit is the tight limit, 1e-14 + 1e-12 |b|.
 */
public class TolAgent {

    static final String ROOT = "org/jquantlib/testsuite/";
    static final double ABS = 1e-14, REL = 1e-12;

    static final class Site {
        long n;
        double units, a, b, least = Double.POSITIVE_INFINITY, most, share;
        String test = "";
    }

    /** A difference whose limit is not known yet. */
    static final class Diff {
        String site;
        double a, b, d, scale;
        boolean used;
    }

    static final class Recent {
        final ArrayDeque< Diff > last = new ArrayDeque<>();
        final Map< String, Diff > largest = new HashMap<>();
    }

    static final Map< String, Site > SITES = new ConcurrentHashMap<>();
    static final ThreadLocal< Recent > RECENT = ThreadLocal.withInitial(Recent::new);
    static final StackWalker WALKER = StackWalker.getInstance();
    static final ClassDesc ME = ClassDesc.of("TolAgent");

    static double unit(final double a, final double b) {
        return ABS + REL * Math.max(Math.abs(a), Math.abs(b));
    }

    static String frame(final boolean outermost) {
        return WALKER.walk(f -> f.filter(x -> x.getClassName().startsWith("org.jquantlib.testsuite.")
                        && !x.getClassName().startsWith("org.jquantlib.testsuite.util."))
                .reduce((x, y) -> outermost ? y : x)
                .map(x -> x.getClassName().substring("org.jquantlib.testsuite.".length()).replace('.', '/')
                        + (outermost ? "#" + x.getMethodName() : ":" + x.getLineNumber()))
                .orElse("?"));
    }

    static String place(final String site) {
        return site.startsWith("util/") ? frame(false) : site;
    }

    /** limit is absolute; NaN if it is not known. */
    static void record(final double a, final double b, final double limit, final String kind, final String where) {
        if ( Double.isNaN(a) || Double.isNaN(b) || Double.isInfinite(a) || Double.isInfinite(b) ) {
            return;
        }
        final double u = unit(a, b), d = Math.abs(a - b), units = d / u, allowed = limit / u;
        final String site = place(where) + "\t" + kind;
        final Site s = SITES.computeIfAbsent(site, k -> new Site());
        synchronized ( s ) {
            if ( s.n++ == 0 || units > s.units ) {
                s.units = Math.max(units, s.units);
                s.a = a;
                s.b = b;
                s.test = frame(true);
            }
            if ( !Double.isNaN(limit) ) {
                s.least = Math.min(s.least, allowed);
                s.most = Math.max(s.most, allowed);
                if ( limit > 0 ) {
                    s.share = Math.max(s.share, d / limit);
                }
            }
        }
    }

    public static double relative(final double a, final double b, final double scale, final String site) {
        return scale == 0.0 ? add(a, b, 0.0, site) : add(a, b, scale, site) / scale;
    }

    public static double absdiff(final double a, final double b, final String site) {
        return add(a, b, 0.0, site);
    }

    /** Equal finite values count as different, so that the limit is looked at for them too. */
    public static int different(final double a, final double b) {
        final int r = Double.compare(a, b);
        return r != 0 || Double.isNaN(a) || Double.isInfinite(a) ? r : 1;
    }

    static double add(final double a, final double b, final double scale, final String site) {
        final Diff x = new Diff();
        x.scale = Math.abs(scale);
        x.site = site;
        x.a = a;
        x.b = b;
        x.d = Math.abs(a - b);
        final Recent r = RECENT.get();
        r.last.addFirst(x);
        if ( r.last.size() > 6 ) {
            final Diff old = r.last.removeLast();
            if ( !old.used ) {
                record(old.a, old.b, Double.NaN, "open", old.site);
            }
            final Diff big = r.largest.get(old.site);
            if ( !old.used && (big == null || old.d > big.d) ) {
                r.largest.put(old.site, old);
            }
        }
        return x.d;
    }

    static String type(final String site) {
        final int i = site.indexOf(':'), j = site.indexOf('$');
        return j > 0 && j < i ? site.substring(0, j) : site.substring(0, i);
    }

    static boolean near(final double x, final double y) {
        return x == y || Math.abs(x - y) <= 1e-13 * Math.abs(x);
    }

    /** Is x this difference, or this difference divided by one of the two values? Then what y allows, in absolute terms. */
    static double allowed(final Diff f, final double x, final double y) {
        if ( f.scale > 0.0 ) {
            return near(x, f.d / f.scale) ? y * f.scale : Double.NaN;
        }
        if ( x == f.d ) {
            return y;
        }
        if ( f.d == 0.0 ) {
            return Double.NaN;
        }
        for ( final double scale : new double[] { Math.abs(f.b), Math.abs(f.a), Math.max(1.0, Math.abs(f.b)),
                Math.max(1.0, Math.abs(f.a)), 0.01 * Math.abs(f.b), 0.01 * Math.abs(f.a) } ) {
            if ( scale > 0 && near(x, f.d / scale) ) {
                return y * scale;
            }
        }
        return Double.NaN;
    }

    static boolean match(final Diff f, final double x, final double y) {
        double limit = allowed(f, x, y);
        if ( Double.isNaN(limit) ) {
            limit = allowed(f, y, x);
        }
        if ( Double.isNaN(limit) || limit < 0 ) {
            return false;
        }
        f.used = true;
        record(f.a, f.b, limit, "compared", f.site);
        return true;
    }

    static void limit(final double x, final double y, final String site) {
        final Recent r = RECENT.get();
        final String type = type(site);
        for ( final Diff f : r.last ) {
            if ( type(f.site).equals(type) && match(f, x, y) ) {
                return;
            }
        }
        for ( final Diff f : r.largest.values() ) {
            if ( type(f.site).equals(type) && f.d > 0 && match(f, x, y) ) {
                r.largest.remove(f.site);
                return;
            }
        }
    }

    public static int cmpl(final double x, final double y, final String site) {
        limit(x, y, site);
        return x > y ? 1 : x == y ? 0 : -1;
    }

    public static int cmpg(final double x, final double y, final String site) {
        limit(x, y, site);
        return x < y ? -1 : x == y ? 0 : 1;
    }

    public static void delta(final double a, final double b, final double delta, final String site) {
        record(a, b, delta, "assertEquals", site);
        org.junit.Assert.assertEquals(a, b, delta);
    }

    public static void delta(final String text, final double a, final double b, final double delta, final String site) {
        record(a, b, delta, "assertEquals", site);
        org.junit.Assert.assertEquals(text, a, b, delta);
    }

    static void arrays(final double[] a, final double[] b, final double delta, final String site) {
        for ( int i = 0; a != null && b != null && i < Math.min(a.length, b.length); i++ ) {
            record(a[i], b[i], delta, "assertArrayEquals", site);
        }
    }

    public static void array(final double[] a, final double[] b, final double delta, final String site) {
        arrays(a, b, delta, site);
        org.junit.Assert.assertArrayEquals(a, b, delta);
    }

    public static void array(final String text, final double[] a, final double[] b, final double delta, final String site) {
        arrays(a, b, delta, site);
        org.junit.Assert.assertArrayEquals(text, a, b, delta);
    }

    public static void exact(final double a, final double b, final String site) {
        record(a, b, 0.0, "exact", site);
    }

    public static void tight(final double a, final double b, final String site) {
        record(a, b, ABS + REL * Math.abs(b), "tight", site);
    }

    public static void loose(final double a, final double b, final String site) {
        record(a, b, 1e-8 + 1e-8 * Math.abs(b), "loose", site);
    }

    public static void within(final double a, final double b, final double tol, final String site) {
        record(a, b, tol + tol * Math.abs(b), "within", site);
    }

    public static void ulps(final double a, final double b, final int n, final String site) {
        record(a, b, n * Math.ulp(1.0) * Math.min(Math.abs(a), Math.abs(b)), "isClose", site);
    }

    public static void premain(final String out, final Instrumentation inst) {
        inst.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(final ClassLoader l, final String name, final Class< ? > c, final ProtectionDomain d,
                    final byte[] bytes) {
                if ( name == null || !name.startsWith(ROOT) || name.equals(ROOT + "util/Tolerance") ) {
                    return null;
                }
                try {
                    final ClassFile cf = ClassFile.of(ClassFile.StackMapsOption.STACK_MAPS_WHEN_REQUIRED);
                    return cf.transformClass(cf.parse(bytes), ClassTransform.transformingMethodBodies(
                            CodeTransform.ofStateful(() -> new Rewrite(name.substring(ROOT.length())))));
                } catch ( final Throwable t ) {
                    System.err.println("TolAgent: " + name + ": " + t);
                    return null;
                }
            }
        });
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try ( PrintWriter w = new PrintWriter(Files.newBufferedWriter(
                    Path.of(out + "-" + ProcessHandle.current().pid() + ".tsv"))) ) {
                SITES.forEach((k, s) -> w.println(k + "\t" + s.n + "\t" + s.units + "\t" + s.least + "\t" + s.most + "\t"
                        + s.share + "\t" + s.a + "\t" + s.b + "\t" + s.test));
            } catch ( final Exception e ) {
                e.printStackTrace();
            }
        }));
    }

    /** Holds back each dsub until it is known whether Math.abs follows. */
    static final class Rewrite implements CodeTransform {
        final String name;
        int line;
        CodeElement held;

        Rewrite(final String name) {
            this.name = name;
        }

        void call(final CodeBuilder b, final String method, final String type) {
            b.loadConstant(name + ":" + line).invokestatic(ME, method, MethodTypeDesc.ofDescriptor(type));
        }

        /** The two doubles of a call stay where they are; a copy goes to the recorder. */
        void copy(final CodeBuilder b, final String method) {
            final int y = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
            final int x = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
            b.dstore(y).dstore(x).dload(x).dload(y);
            call(b, method, "(DDLjava/lang/String;)V");
            b.dload(x).dload(y);
        }

        @Override
        public void accept(final CodeBuilder b, final CodeElement e) {
            if ( e instanceof final LineNumber n ) {
                line = n.line();
            }
            if ( held != null ) {
                final CodeElement sub = held;
                held = null;
                if ( e instanceof final InvokeInstruction i && i.owner().asInternalName().equals("java/lang/Math")
                        && i.name().equalsString("abs") && i.type().equalsString("(D)D") ) {
                    call(b, "absdiff", "(DDLjava/lang/String;)D");
                    return;
                }
                b.with(sub);
            }
            if ( e instanceof final OperatorInstruction o ) {
                if ( o.opcode() == Opcode.DSUB ) {
                    held = e;
                    return;
                }
                if ( o.opcode() == Opcode.DCMPL || o.opcode() == Opcode.DCMPG ) {
                    call(b, o.opcode() == Opcode.DCMPL ? "cmpl" : "cmpg", "(DDLjava/lang/String;)I");
                    return;
                }
            }
            if ( e instanceof final InvokeInstruction i && i.opcode() == Opcode.INVOKESTATIC ) {
                final String owner = i.owner().asInternalName(), m = i.name().stringValue(), t = i.type().stringValue();
                if ( owner.equals(ROOT + "util/Utilities") && m.equals("relativeError") && t.equals("(DDD)D") ) {
                    call(b, "relative", "(DDDLjava/lang/String;)D");
                    return;
                }
                if ( name.equals("util/ReferenceCheck") && owner.equals("java/lang/Double") && m.equals("compare") ) {
                    b.invokestatic(ME, "different", MethodTypeDesc.ofDescriptor("(DD)I"));
                    return;
                }
                if ( owner.equals("org/junit/Assert") && m.equals("assertEquals") ) {
                    if ( t.equals("(DDD)V") ) {
                        call(b, "delta", "(DDDLjava/lang/String;)V");
                        return;
                    }
                    if ( t.equals("(Ljava/lang/String;DDD)V") ) {
                        call(b, "delta", "(Ljava/lang/String;DDDLjava/lang/String;)V");
                        return;
                    }
                }
                if ( owner.equals("org/junit/Assert") && m.equals("assertArrayEquals") ) {
                    if ( t.equals("([D[DD)V") ) {
                        call(b, "array", "([D[DDLjava/lang/String;)V");
                        return;
                    }
                    if ( t.equals("(Ljava/lang/String;[D[DD)V") ) {
                        call(b, "array", "(Ljava/lang/String;[D[DDLjava/lang/String;)V");
                        return;
                    }
                }
                if ( owner.equals(ROOT + "util/Tolerance") && t.equals("(DD)Z") ) {
                    copy(b, m);
                } else if ( owner.equals(ROOT + "util/Tolerance") && t.equals("(DDDLjava/lang/String;)Z") ) {
                    final int why = b.allocateLocal(java.lang.classfile.TypeKind.REFERENCE);
                    final int tol = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    final int y = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    final int x = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    b.astore(why).dstore(tol).dstore(y).dstore(x).dload(x).dload(y).dload(tol);
                    call(b, "within", "(DDDLjava/lang/String;)V");
                    b.dload(x).dload(y).dload(tol).aload(why);
                } else if ( owner.equals("org/jquantlib/math/Closeness") && t.equals("(DDI)Z") ) {
                    final int n = b.allocateLocal(java.lang.classfile.TypeKind.INT);
                    final int y = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    final int x = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    b.istore(n).dstore(y).dstore(x).dload(x).dload(y).iload(n);
                    call(b, "ulps", "(DDILjava/lang/String;)V");
                    b.dload(x).dload(y).iload(n);
                } else if ( owner.equals("org/jquantlib/math/Closeness") && t.equals("(DD)Z") ) {
                    final int y = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    final int x = b.allocateLocal(java.lang.classfile.TypeKind.DOUBLE);
                    b.dstore(y).dstore(x).dload(x).dload(y).loadConstant(42);
                    call(b, "ulps", "(DDILjava/lang/String;)V");
                    b.dload(x).dload(y);
                }
            }
            b.with(e);
        }

        @Override
        public void atEnd(final CodeBuilder b) {
            if ( held != null ) {
                b.with(held);
            }
        }
    }
}
