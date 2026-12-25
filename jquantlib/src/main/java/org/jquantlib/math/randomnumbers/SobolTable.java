/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.math.randomnumbers;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.zip.InflaterInputStream;

/** Reads the tables that {@code migration-harness/tools/extract-sobol-tables.py} wrote. */
final class SobolTable {

    private SobolTable() {
        // only static members
    }

    /**
     * @param rows the number of rows
     * @param text rows of integers of 7 bits per byte, lowest first, each row led by its length; deflated, in Base64
     */
    static int[][] decode(final int rows, final String... text) {
        final byte[] deflated = Base64.getDecoder().decode(String.join("", text));
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(deflated))) {
            final byte[] bytes = in.readAllBytes();
            final int[] at = { 0 };
            final int[][] result = new int[rows][];
            for ( int i = 0; i < rows; i++ ) {
                result[i] = new int[next(bytes, at)];
                for ( int j = 0; j < result[i].length; j++ ) {
                    result[i][j] = next(bytes, at);
                }
            }
            return result;
        } catch ( final IOException e ) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static int next(final byte[] bytes, final int[] at) {
        int value = 0;
        int shift = 0;
        while ( bytes[at[0]] < 0 ) {
            value |= (bytes[at[0]++] & 127) << shift;
            shift += 7;
        }
        return value | bytes[at[0]++] << shift;
    }
}
