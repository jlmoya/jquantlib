/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.math.transcendental;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Test;

/** The library calls the functions of {@code JQuantMath}, which round as C++ does, and not those of {@code Math}. */
public class MathCallsTest {

    private static final Path SOURCE = Path.of("src/main/java/org/jquantlib");
    private static final Pattern IGNORED = Pattern.compile(
            "/\\*.*?\\*/|//[^\\n]*+|'(?:\\\\.|[^'\\\\])'|\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"", Pattern.DOTALL);
    private static final Pattern PLAIN = Pattern.compile("(?<![\\w.])(?:Strict)?Math(?:\\.|::)(?:exp|log|pow|sin|cos|sinh|cosh|tanh)\\b");
    /** Java is exact for these. */
    private static final Pattern SQUARE_OR_ROOT = Pattern.compile(",\\s*(?:2|2\\.0|0\\.5)\\s*\\)");

    @Test
    public void librarySourceDoesNotCallPlainMath() throws IOException {
        final List<String> plain = new ArrayList<>();
        int files = 0;
        try (Stream<Path> paths = Files.walk(SOURCE)) {
            for (final Path path : paths.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                files++;
                if (path.getParent().endsWith("transcendental")) {
                    continue;
                }
                final String text = IGNORED.matcher(Files.readString(path)).replaceAll(" ");
                final Matcher call = PLAIN.matcher(text);
                while (call.find()) {
                    if (!(call.group().endsWith("pow") && isSquareOrRoot(text, call.end()))) {
                        plain.add(SOURCE.relativize(path) + ": " + call.group());
                    }
                }
            }
        }
        assertTrue("source not found in " + SOURCE.toAbsolutePath(), files > 1000);
        assertEquals(plain.size() + " calls: " + plain, 0, plain.size());
    }

    private static boolean isSquareOrRoot(final String text, final int open) {
        int depth = 0;
        int comma = -1;
        for (int i = open; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                if (--depth == 0) {
                    return comma >= 0 && SQUARE_OR_ROOT.matcher(text.substring(comma, i + 1)).matches();
                }
            } else if (c == ',' && depth == 1) {
                comma = i;
            }
        }
        return false;
    }
}
