/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.math.matrixutilities;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.LUDecomposition;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.matrixutilities.internal.Address;
import org.junit.Test;

/**
 * A range is a view of a part of an array or matrix: an operation on it gives what the same operation gives on a copy
 * of that part, and leaves the rest as it was. C++ has iterators in place of views.
 */
public class RangeTest {

    private static final int ROWS = 7;
    private static final int COLS = 8;

    private final List<String> failures = new ArrayList<>();

    /** Different elements, so that every wrong address shows. */
    private static double element(final int row, final int col) {
        return 100.0 + (37 * (row * COLS + col)) % 59;
    }

    private static Matrix matrix(final Set<Address.Flags> flags) {
        final Matrix m = new Matrix(ROWS, COLS, flags);
        final int o = m.offset();
        for (int i = 0; i < ROWS; i++) {
            for (int j = 0; j < COLS; j++) {
                m.set(i + o, j + o, element(i, j));
            }
        }
        return m;
    }

    private static double[][] elements(final Matrix m) {
        final int o = m.offset();
        final double[][] result = new double[m.rows()][m.cols()];
        for (int i = 0; i < m.rows(); i++) {
            for (int j = 0; j < m.cols(); j++) {
                result[i][j] = m.get(i + o, j + o);
            }
        }
        return result;
    }

    private static double[] elements(final Array a) {
        final double[] result = new double[a.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = a.get(a.begin() + i);
        }
        return result;
    }

    private static String text(final Object o) {
        return o instanceof Matrix m ? Arrays.deepToString(elements(m))
                : o instanceof Array a ? Arrays.toString(elements(a)) : String.valueOf(o);
    }

    private void compare(final String name, final String expected, final java.util.function.Supplier<String> f) {
        String actual;
        try {
            actual = f.get();
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        if (!expected.equals(actual)) {
            failures.add(name + ": " + actual + ", expected " + expected);
        }
    }

    /** The parent with the elements of the part replaced. */
    private static String parent(final int[] rows, final int[] cols, final double[][] part) {
        final double[][] all = elements(matrix(EnumSet.noneOf(Address.Flags.class)));
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < cols.length; j++) {
                all[rows[i]][cols[j]] = part[i][j];
            }
        }
        return Arrays.deepToString(all);
    }

    private static int[] shifted(final int[] indexes, final int by) {
        return Arrays.stream(indexes).map(i -> i + by).toArray();
    }

    private void checkFailures() {
        assertEquals(failures.size() + " differ: " + failures, 0, failures.size());
    }

    @Test
    public void matrixRanges() {
        final int[] rows = {2, 3, 4};
        final int[] cols = {1, 2, 3, 4};
        final int[] someRows = {5, 1, 2};
        final int[] someCols = {6, 0, 3, 4};
        for (final Set<Address.Flags> flags : List.of(EnumSet.noneOf(Address.Flags.class),
                EnumSet.of(Address.Flags.FORTRAN))) {
            final int o = flags.isEmpty() ? 0 : 1;
            check(flags + " range", flags, rows, cols, m -> m.range(2 + o, 5 + o, 1 + o, 5 + o));
            check(flags + " range of a range", flags, rows, cols,
                    m -> m.range(1 + o, 6 + o, 1 + o, 7 + o).range(1 + o, 4 + o, o, 4 + o));
            check(flags + " chosen rows", flags, someRows, cols, m -> m.range(shifted(someRows, o), 1 + o, 5 + o));
            check(flags + " chosen columns", flags, rows, someCols, m -> m.range(2 + o, 5 + o, shifted(someCols, o)));
            check(flags + " chosen", flags, someRows, someCols,
                    m -> m.range(shifted(someRows, o), shifted(someCols, o)));
            check(flags + " range of chosen", flags, new int[] {1, 2, 3}, new int[] {0, 3, 4, 7},
                    m -> m.range(shifted(new int[] {5, 1, 2, 3}, o), shifted(new int[] {6, 0, 3, 4, 7}, o))
                            .range(1 + o, 4 + o, 1 + o, 5 + o));
            check(flags + " chosen of a range", flags, new int[] {3, 1, 4}, new int[] {5, 2, 3, 4},
                    m -> m.range(1 + o, 6 + o, 2 + o, 7 + o)
                            .range(shifted(new int[] {2, 0, 3}, o), shifted(new int[] {3, 0, 1, 2}, o)));
        }
        checkFailures();
    }

    private void check(final String name, final Set<Address.Flags> flags, final int[] rows, final int[] cols,
            final Function<Matrix, Matrix> view) {
        final double[][] part = new double[rows.length][cols.length];
        for (int i = 0; i < rows.length; i++) {
            for (int j = 0; j < cols.length; j++) {
                part[i][j] = element(rows[i], cols[j]);
            }
        }
        final double[][] other = {{2, 3, 5, 7}, {11, 13, 17, 19}, {23, 29, 31, 37}};
        final Map<String, Function<Matrix, Object>> operations = new LinkedHashMap<>();
        operations.put("elements", m -> m);
        operations.put("fill", m -> m.fill(-1.0));
        operations.put("fill from", m -> m.fill(new Matrix(other, flags)));
        operations.put("addAssign", m -> m.addAssign(new Matrix(other)));
        operations.put("subAssign", m -> m.subAssign(new Matrix(other)));
        operations.put("mulAssign", m -> m.mulAssign(3.0));
        operations.put("divAssign", m -> m.divAssign(4.0));
        operations.put("negative", Matrix::negative);
        operations.put("add", m -> m.add(new Matrix(other)));
        operations.put("sub", m -> new Matrix(other).sub(m));
        operations.put("mul", m -> m.mul(3.0));
        operations.put("div", m -> m.div(4.0));
        operations.put("mul array", m -> m.mul(new Array(new double[] {1, 2, 3, 4})));
        operations.put("mul matrix", m -> m.mul(m.transpose()));
        operations.put("sort", Matrix::sort);
        operations.put("clone", Matrix::clone);
        operations.put("copy", Matrix::new);
        operations.put("toFortran", Matrix::toFortran);
        operations.put("toJava", Matrix::toJava);
        operations.put("swap", m -> {
            final Matrix from = new Matrix(other, flags);
            m.swap(from);
            return text(m) + text(from);
        });
        operations.put("fillRow", m -> {
            m.fillRow(1 + m.offset(), new Array(new double[] {1, 2, 3, 4}));
            return m;
        });
        operations.put("fillCol", m -> {
            m.fillCol(2 + m.offset(), new Array(new double[] {1, 2, 3}));
            return m;
        });
        operations.put("diagonal", m -> m.range(m.offset(), 3 + m.offset(), m.offset(), 3 + m.offset()).diagonal());
        operations.forEach((operation, f) -> {
            final Matrix copy = new Matrix(part, flags);
            final String expected = switch (operation) {
                // the plain matrix has these from the elements themselves
                case "sort" -> text(sorted(part));
                case "diagonal" -> Arrays.toString(new double[] {part[0][0], part[1][1], part[2][2]});
                default -> text(f.apply(copy));
            };
            final double[][] left = "sort".equals(operation) ? elements(sorted(part)) : elements(copy);
            final Matrix[] m = new Matrix[1];
            compare(name + "/" + operation, expected, () -> {
                m[0] = matrix(flags);
                return text(f.apply(view.apply(m[0])));
            });
            compare(name + "/" + operation + "/parent", parent(rows, cols, left), () -> text(m[0]));
        });
    }

    private static Matrix sorted(final double[][] part) {
        final double[] all = Arrays.stream(part).flatMapToDouble(Arrays::stream).sorted().toArray();
        final Matrix result = new Matrix(part.length, part[0].length);
        for (int i = 0; i < all.length; i++) {
            result.set(i / part[0].length, i % part[0].length, all[i]);
        }
        return result;
    }

    @Test
    public void arrayRanges() {
        for (final Set<Address.Flags> flags : List.of(EnumSet.noneOf(Address.Flags.class),
                EnumSet.of(Address.Flags.FORTRAN))) {
            final int o = flags.isEmpty() ? 0 : 1;
            checkArray(flags + " row", flags, new int[] {3}, new int[] {2, 3, 4, 5}, m -> m.rangeRow(3 + o, 2 + o, 6 + o));
            checkArray(flags + " column", flags, new int[] {1, 2, 3, 4}, new int[] {5},
                    m -> m.rangeCol(5 + o, 1 + o, 5 + o),
                    m -> m.range(1 + o, 6 + o, 2 + o, 7 + o).rangeCol(3 + o, o, 4 + o));
            checkArray(flags + " part of a row", flags, new int[] {3}, new int[] {2, 3, 4, 5},
                    m -> m.rangeRow(3 + o).range(2 + o, 6 + o));
        }
        checkFailures();
    }

    @SafeVarargs
    private void checkArray(final String name, final Set<Address.Flags> flags, final int[] rows, final int[] cols,
            final Function<Matrix, Array>... views) {
        final double[] part = new double[4];
        for (int i = 0; i < 4; i++) {
            part[i] = element(rows[Math.min(i, rows.length - 1)], cols[Math.min(i, cols.length - 1)]);
        }
        final double[] other = {2, 3, 5, 7};
        final Map<String, Function<Array, Object>> operations = new LinkedHashMap<>();
        operations.put("elements", a -> a);
        operations.put("fill", a -> a.fill(-1.0));
        operations.put("fill from", a -> a.fill(new Array(other.clone(), flags)));
        operations.put("swap", a -> {
            final Array from = new Array(other.clone(), flags);
            a.swap(from);
            return text(a) + text(from);
        });
        operations.put("addAssign", a -> a.addAssign(new Array(other.clone())));
        operations.put("mulAssign", a -> a.mulAssign(3.0));
        operations.put("sort", Array::sort);
        operations.put("clone", Array::clone);
        operations.put("copy", Array::new);
        operations.put("min", Array::min);
        operations.put("max", Array::max);
        operations.put("accumulate", Array::accumulate);
        for (final Function<Matrix, Array> view : views) {
            operations.forEach((operation, f) -> {
                final Array copy = new Array(part.clone(), flags);
                final String expected = "accumulate".equals(operation) ? String.valueOf(Arrays.stream(part).sum())
                        : text(f.apply(copy));
                final double[] left = elements(copy);
                final double[][] all = new double[rows.length][cols.length];
                for (int i = 0; i < 4; i++) {
                    all[Math.min(i, rows.length - 1)][Math.min(i, cols.length - 1)] = left[i];
                }
                final Matrix[] m = new Matrix[1];
                compare(name + "/" + operation, expected, () -> {
                    m[0] = matrix(flags);
                    return text(f.apply(view.apply(m[0])));
                });
                compare(name + "/" + operation + "/parent", parent(rows, cols, all), () -> text(m[0]));
            });
        }
    }

    @Test
    public void rangeOfAnArray() {
        final double[] values = {5, 4, 3, 2, 1, 0};
        for (final Set<Address.Flags> flags : List.of(EnumSet.noneOf(Address.Flags.class),
                EnumSet.of(Address.Flags.FORTRAN))) {
            final int o = flags.isEmpty() ? 0 : 1;
            final Array a = new Array(values.clone(), flags);
            compare(flags + " fill", "[5.0, 4.0, 9.0, 9.0, 1.0, 0.0]", () -> {
                a.range(2 + o, 4 + o).fill(9.0);
                return text(a);
            });
            compare(flags + " fill the last", "[5.0, 4.0, 9.0, 9.0, 7.0, 8.0]", () -> {
                a.range(4 + o).fill(new Array(new double[] {7, 8}, flags));
                return text(a);
            });
            compare(flags + " sort", "[4.0, 5.0, 9.0, 9.0, 7.0, 8.0]", () -> {
                a.range(o, 2 + o).sort();
                return text(a);
            });
            compare(flags + " clone", "[9.0, 7.0, 8.0]", () -> text(a.range(3 + o).clone()));
        }
        checkFailures();
    }

    @Test
    public void solvingKeepsTheRightHandSide() {
        final Matrix a = new Matrix(new double[][] {{1, 2}, {4, 2}});
        final Matrix b = new Matrix(new double[][] {{5, 8}, {8, 14}});
        assertEquals("[[1.0, 2.0], [2.0, 3.0]]", text(new LUDecomposition(a).solve(b)));
        assertEquals("[[5.0, 8.0], [8.0, 14.0]]", text(b));
    }
}
