/*
 Copyright (C) 2008 Srinivas Hasti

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

package org.jquantlib.time;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * To convert short and long format string representations to period object.
 *
 * @author Srinivas Hasti
 */
public final class PeriodParser {

    /**
     * To convert the string to Period.
     *
     * @param str
     * @return period derived from str
     */
    public static Period parse(final String str) {
        // QuantLib v1.44.1 dataparsers.cpp:40-43 counts bytes. Each UTF-16 code unit
        // needs at most three UTF-8 bytes, so short periods need no encoding.
        final int length = str.length();
        final int bytes = length == 1 || (length > 50 / 3 && length <= 50)
                ? str.getBytes(StandardCharsets.UTF_8).length : length;
        QL.require(bytes > 1, "period string length must be at least 2");
        QL.require(bytes <= 50, "period string length can be at most 50");
        final List< String > parts = new ArrayList<>();
        String rest = str;
        int count = 0;
        while ( !rest.isEmpty() ) {
            final int end = indexOfUnit(rest) + 1;
            if ( end == 0 ) {
                throw new LibraryException("no units found while parsing" + rest);
            }
            parts.add(rest.substring(0, end));
            rest = rest.substring(end);
            count++;
            QL.require(count < bytes, "unknown '" + str + "' unit");
        }

        final Period result = parseOnePeriod(parts.get(0));
        for ( int i = 1; i < parts.size(); i++ ) {
            result.addAssign(parseOnePeriod(parts.get(i)));
        }
        return result;
    }

    /** A number followed by its unit, such as {@code 3M}. */
    public static Period parseOnePeriod(final String str) {
        QL.require(str.length() > 1, "single period require a string of at least 2 characters");
        final int unit = indexOfUnit(str);
        QL.require(unit == str.length() - 1, "unknown '" + str.substring(str.length() - 1) + "' unit");
        final TimeUnit units = switch ( Character.toUpperCase(str.charAt(unit)) ) {
            case 'D' -> TimeUnit.Days;
            case 'W' -> TimeUnit.Weeks;
            case 'M' -> TimeUnit.Months;
            default -> TimeUnit.Years;
        };

        int begin = 0;
        while ( begin < unit && "-+0123456789".indexOf(str.charAt(begin)) == -1 ) {
            begin++;
        }
        QL.require(begin < unit, "no numbers of " + units + " provided");
        return new Period(number(str, begin, units), units);
    }

    private static int indexOfUnit(final String str) {
        for ( int i = 0; i < str.length(); i++ ) {
            if ( "DdWwMmYy".indexOf(str.charAt(i)) != -1 ) {
                return i;
            }
        }
        return -1;
    }

    /** The integer that starts at the given place; what follows its digits is left out, as std::stoi does. */
    private static int number(final String str, final int begin, final TimeUnit units) {
        final int digits = "-+".indexOf(str.charAt(begin)) == -1 ? begin : begin + 1;
        int end = digits;
        while ( str.charAt(end) >= '0' && str.charAt(end) <= '9' ) {
            end++;
        }
        final String failure = "unable to parse the number of units of " + units + " in '" + str + "'. Error:stoi: ";
        QL.require(end > digits, failure + "no conversion");
        try {
            return Integer.parseInt(str.substring(begin, end));
        } catch ( final NumberFormatException e ) {
            throw new LibraryException(failure + "out of range");
        }
    }

}
