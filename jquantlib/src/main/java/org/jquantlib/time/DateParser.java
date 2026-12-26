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

/**
 * Helper class to parse Strings to Date
 *
 * @author Srinivas Hasti
 * @author Zahid Hussain
 * @Changes: Sep 2009: Used correct method to parse date and format strings in parse method.
 *
 */
public class DateParser {

    /**
     * Convert ISO format strings to Date. Ex: 2008-03-31
     *
     * @param str
     * @return Date
     */
    public static Date parseISO(final String str) {
        QL.require(str.length() == 10 && str.charAt(4) == '-' && str.charAt(7) == '-',
                "invalid format");

        final int year = isoField(str, 0, 4);
        final int month = isoField(str, 5, 7);
        final int day = isoField(str, 8, 10);
        return new Date(day, month, year);
    }

    // v1.44.1 dataparsers.cpp:108-115 uses std::stoi on each fixed-width field.
    private static int isoField(final String text, int pos, final int end) {
        while (pos < end && (text.charAt(pos) == ' ' || (text.charAt(pos) >= '\t' && text.charAt(pos) <= '\r'))) {
            ++pos;
        }
        final boolean negative = pos < end && text.charAt(pos) == '-';
        if (negative || (pos < end && text.charAt(pos) == '+')) {
            ++pos;
        }
        final int first = pos;
        int value = 0;
        while (pos < end && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') {
            value = 10 * value + (text.charAt(pos++) - '0');
        }
        if (pos == first) {
            throw new NumberFormatException("stoi: no conversion");
        }
        return negative ? -value : value;
    }

    /**
     * Convert the String with separator '/' to Date using the format specified.
     *
     * For example: "2008/03/31", "yyyy/MM/dd"
     *
     * @param str
     * @param fmt
     * @return Date
     */
    public static Date parse(final String str, final String fmt) {
        String[] slist = null;
        String[] flist = null;
        int d = 0, m = 0, y = 0;

        slist = str.split("/");
        flist = fmt.split("/");

        Date date;

        if ( slist.length != flist.length ) {
            date = new Date();
        } else {
            for ( int i = 0; i < flist.length; i++ ) {
                final String sub = flist[i];
                if ( sub.equalsIgnoreCase("dd") ) {
                    d = Integer.parseInt(slist[i]);
                } else if ( sub.equalsIgnoreCase("mm") ) {
                    m = Integer.parseInt(slist[i]);
                } else if ( sub.equalsIgnoreCase("yyyy") ) {
                    y = Integer.parseInt(slist[i]);
                    if ( y < 100 ) {
                        y += 2000;
                    }
                }
            }
            date = new Date(d, m, y);
        }

        // QL.debug(date.isoDate().toString());
        return date;
    }

    /**
     * Parse the date fields of a Boost date_input_facet format, as in
     * QuantLib v1.44.1 ql/utilities/dataparsers.cpp:92-102.
     * Separators consume a character and parsed weekdays do not constrain the date.
     */
    public static Date parseFormatted(final String str, final String fmt) {
        final String input = str.stripLeading();
        int year = 1400, month = 1, day = 1, ordinal = 0;
        int pos = 0;
        for ( int i = 0; i < fmt.length() && pos < input.length(); ++i ) {
            if ( fmt.charAt(i) != '%' ) {
                ++pos;
                continue;
            }
            if ( ++i == fmt.length() ) {
                break;
            }
            final char token = fmt.charAt(i);
            switch ( token ) {
                case '%' -> ++pos;
                case 'a', 'A', 'b', 'B' -> {
                    final String[] names = switch ( token ) {
                        case 'a' -> Names.SHORT_WEEKDAYS;
                        case 'A' -> Names.WEEKDAYS;
                        case 'b' -> Names.SHORT_MONTHS;
                        default -> Names.MONTHS;
                    };
                    int index = 0;
                    while ( index < names.length && (names[index].isEmpty()
                            || !input.regionMatches(true, pos, names[index], 0, names[index].length())) ) {
                        ++index;
                    }
                    if ( index == names.length ) {
                        return failedExtraction();
                    }
                    pos += names[index].length();
                    if ( token == 'b' || token == 'B' ) {
                        month = index + 1;
                    }
                }
                case 'Y', 'y', 'm', 'd', 'e', 'j' -> {
                    final int width = token == 'Y' ? 4 : token == 'j' ? 3 : 2;
                    if ( pos + width > input.length() ) {
                        return failedExtraction();
                    }
                    int value = 0;
                    for ( int n = 0; n < width; ++n ) {
                        final char digit = input.charAt(pos++);
                        if ( token == 'e' && n == 0 && digit == ' ' ) {
                            continue;
                        }
                        if ( digit < '0' || digit > '9' ) {
                            return failedExtraction();
                        }
                        value = 10 * value + digit - '0';
                    }
                    switch ( token ) {
                        case 'Y' -> year = value;
                        case 'y' -> year = 2000 + value;
                        case 'm' -> month = value;
                        case 'd', 'e' -> day = value;
                        case 'j' -> {
                            if ( value < 1 || value > 366 ) {
                                return failedExtraction();
                            }
                            ordinal = value;
                        }
                    }
                }
                default -> { /* Boost ignores unknown conversions. */ }
            }
        }
        if ( year < 1400 || month < 1 || month > 12 || day < 1 || day > 31 ) {
            return failedExtraction();
        }
        final java.time.LocalDate first = java.time.LocalDate.of(year, ordinal > 0 ? 1 : month, 1);
        if ( ordinal == 0 && day > first.lengthOfMonth() ) {
            return failedExtraction();
        }
        final java.time.LocalDate parsed = first.plusDays((ordinal > 0 ? ordinal : day) - 1L);
        return new Date(Date.minDate().serialNumber() + parsed.toEpochDay() - EPOCH_1901);
    }

    private static final long EPOCH_1901 = java.time.LocalDate.of(1901, 1, 1).toEpochDay();

    private static Date failedExtraction() {
        // Boost leaves a not-a-date-time value. Its day difference narrowed
        // to QuantLib's Integer is -2, so the Date range check reports 365.
        return new Date(Date.minDate().serialNumber() - 2);
    }

    private static final class Names {
        private static final java.text.DateFormatSymbols ENGLISH =
                java.text.DateFormatSymbols.getInstance(java.util.Locale.ENGLISH);
        static final String[] MONTHS = ENGLISH.getMonths();
        static final String[] SHORT_MONTHS = ENGLISH.getShortMonths();
        static final String[] WEEKDAYS = ENGLISH.getWeekdays();
        static final String[] SHORT_WEEKDAYS = ENGLISH.getShortWeekdays();
    }
}
