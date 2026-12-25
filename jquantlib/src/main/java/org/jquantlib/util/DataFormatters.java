/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

/*
 Copyright (C) 2005 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.util;

/** Text of numbers in messages; C++ {@code ql/utilities/dataformatters.hpp}. */
public final class DataFormatters {

    private DataFormatters() {
        // static methods only
    }

    /** 1st, 2nd, 3rd, 4th... As in C++ only 11, 12 and 13 are special, so that 111 gives 111st. */
    public static String ordinal(final int n) {
        if ( n == 11 || n == 12 || n == 13 ) {
            return n + "th";
        }
        return switch ( n % 10 ) {
            case 1 -> n + "st";
            case 2 -> n + "nd";
            case 3 -> n + "rd";
            default -> n + "th";
        };
    }
}
