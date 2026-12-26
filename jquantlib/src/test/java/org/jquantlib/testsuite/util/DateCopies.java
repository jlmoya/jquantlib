/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.util;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.Pair;

/**
 * Checks that objects own their dates, as in C++ where a date is a value: they change neither with a date they were
 * given nor with one they hand out.
 */
public final class DateCopies {

    /** The dates given to one object. */
    public static final class Given {
        private final List<Date> dates = new ArrayList<>();

        /** 16 September 2015 and that many days, as a new object. */
        public Date day(final int days) {
            final Date d = new Date(16, Month.September, 2015).addAssign(days);
            dates.add(d);
            return d;
        }

        private void move() {
            dates.forEach(d -> d.addAssign(1000));
        }
    }

    private final List<String> wrong = new ArrayList<>();

    public void check(final String what, final Function<Given, Object> make) {
        final Given given = new Given();
        final Object made = make.apply(given);
        final Map<String, String> before = dates(made);
        if (before.isEmpty()) {
            wrong.add(what + " has no dates");
        }
        given.move();
        compare(what + " keeps the date it was given", before, dates(made));
        for (final Method m : made.getClass().getMethods()) {
            if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers()) && !m.isSynthetic()
                    && !m.getName().equals("clone")
                    && m.getGenericReturnType().getTypeName().contains(Date.class.getName())) {
                final Map<String, String> now;
                final Object handedOut;
                try {
                    m.setAccessible(true);
                    m.invoke(made); // it may calculate first
                    now = dates(made);
                    handedOut = m.invoke(made);
                } catch (final ReflectiveOperationException e) {
                    continue; // it needs more than this object has
                }
                change(handedOut);
                compare(what + "." + m.getName() + "() hands out its own date", now, dates(made));
            }
        }
    }

    /** Changes a date, or the dates in a list, an array, a pair or the keys of a map. */
    private static void change(final Object value) {
        if (value instanceof final Date d) {
            d.addAssign(d.year() > 2100 ? -1000 : 1000); // the last date that there can be is one of them
        } else if (value instanceof final Date[] many) {
            for (final Date d : many) {
                change(d);
            }
            Arrays.fill(many, null);
        } else if (value instanceof final Iterable<?> many) {
            many.forEach(DateCopies::change);
        } else if (value instanceof final Map<?, ?> map) {
            map.keySet().forEach(DateCopies::change);
        } else if (value instanceof final Pair<?, ?> pair) {
            change(pair.first());
            change(pair.second());
        }
    }

    private void compare(final String what, final Map<String, String> before, final Map<String, String> after) {
        for (final Map.Entry<String, String> e : before.entrySet()) {
            if (!e.getValue().equals(after.get(e.getKey()))) {
                wrong.add(what + ": " + e.getKey());
            }
        }
    }

    public void assertAllOwned() {
        if (!wrong.isEmpty()) {
            throw new AssertionError(wrong.size() + " dates are shared:\n  " + String.join("\n  ", wrong));
        }
    }

    /** The fields of an object that hold dates, alone or in a collection. */
    private static Map<String, String> dates(final Object o) {
        final Map<String, String> dates = new TreeMap<>();
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (final Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !c.getName().startsWith("org.jquantlib")) {
                    continue;
                }
                final StringBuilder text = new StringBuilder();
                try {
                    f.setAccessible(true);
                    append(text, f.get(o));
                } catch (final IllegalAccessException e) {
                    throw new AssertionError(e);
                }
                if (text.length() > 0) {
                    dates.put(c.getSimpleName() + "." + f.getName(), text.toString());
                }
            }
        }
        return dates;
    }

    private static void append(final StringBuilder text, final Object value) {
        if (value instanceof final Date d) {
            text.append(d.serialNumber()).append(' ');
        } else if (value instanceof final Map<?, ?> map) {
            map.keySet().forEach(k -> append(text, k));
        } else if (value instanceof final Pair<?, ?> pair) {
            append(text, pair.first());
            append(text, pair.second());
        } else if (value instanceof final Iterable<?> many) {
            many.forEach(v -> append(text, v));
        } else if (value != null && value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive()) {
            for (int i = 0; i < Array.getLength(value); ++i) {
                append(text, Array.get(value, i));
            }
        }
    }
}
