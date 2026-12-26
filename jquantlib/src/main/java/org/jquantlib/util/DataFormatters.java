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

import org.jquantlib.math.Constants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Text of numbers in messages; C++ {@code ql/utilities/dataformatters.hpp}. */
public final class DataFormatters {

    private DataFormatters() {
        // static methods only
    }

    /** A number as C++ prints it by default, with six significant digits. */
    public static String number(final double x) {
        return number(x, 6);
    }

    /** A number as C++ prints it with {@code std::setprecision(digits)}. */
    public static String number(final double x, final int digits) {
        if ( x == 0.0 || Double.isNaN(x) || Double.isInfinite(x) ) {
            return withoutDigits(x);
        }
        final BigDecimal rounded = new BigDecimal(x).round(new MathContext(digits, RoundingMode.HALF_EVEN));
        final int exponent = rounded.precision() - rounded.scale() - 1;
        if ( exponent >= -4 && exponent < digits ) {
            return rounded.stripTrailingZeros().toPlainString();
        }
        return rounded.scaleByPowerOfTen(-exponent).stripTrailingZeros().toPlainString() + exponent(exponent);
    }

    /** A number as C++ prints it with {@code std::scientific}. */
    public static String scientific(final double x) {
        if ( Double.isNaN(x) || Double.isInfinite(x) ) {
            return withoutDigits(x);
        }
        if ( x == 0.0 ) {
            return withoutDigits(x) + ".000000e+00";
        }
        final BigDecimal rounded = new BigDecimal(x).round(new MathContext(7, RoundingMode.HALF_EVEN));
        final int exponent = rounded.precision() - rounded.scale() - 1;
        return rounded.scaleByPowerOfTen(-exponent).setScale(6, RoundingMode.UNNECESSARY).toPlainString()
                + exponent(exponent);
    }

    /** A rate as a percentage: 4.250000 %. */
    public static String rate(final double x) {
        if ( x == Constants.NULL_REAL ) {
            return "null";
        }
        return fixed(x * 100.0, 6) + " %";
    }

    /** A number as C++ prints it with {@code std::fixed} and {@code std::setprecision(digits)}. */
    public static String fixed(final double x, final int digits) {
        if ( Double.isNaN(x) || Double.isInfinite(x) ) {
            return withoutDigits(x);
        }
        final BigDecimal rounded = new BigDecimal(x).setScale(digits, RoundingMode.HALF_EVEN);
        final String sign = rounded.signum() == 0 && Math.copySign(1.0, x) < 0.0 ? "-" : "";
        return sign + rounded.toPlainString();
    }

    /** ( 1 0.25 ) */
    public static String sequence(final double... values) {
        final StringBuilder text = new StringBuilder("( ");
        for ( final double x : values ) {
            text.append(number(x)).append(' ');
        }
        return text.append(')').toString();
    }

    private static String withoutDigits(final double x) {
        if ( Double.isNaN(x) ) {
            return "nan";
        }
        final String sign = Math.copySign(1.0, x) < 0.0 ? "-" : "";
        return sign + (x == 0.0 ? "0" : "inf");
    }

    private static String exponent(final int exponent) {
        final int size = Math.abs(exponent);
        return (exponent < 0 ? "e-" : "e+") + (size < 10 ? "0" : "") + size;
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
