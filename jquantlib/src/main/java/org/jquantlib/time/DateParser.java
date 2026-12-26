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

import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;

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
        // QuantLib v1.44.1 dataparsers.cpp:108-115 indexes bytes, including the separators.
        QL.require(str.length() <= 10, "invalid format");
        final String input;
        try {
            input = streamBytes(str);
        } catch (final CharacterCodingException e) {
            throw new LibraryException("invalid format", e);
        }
        QL.require(input.length() == 10 && input.charAt(4) == '-' && input.charAt(7) == '-',
                "invalid format");

        final int year = isoField(input, 0, 4);
        final int month = isoField(input, 5, 7);
        final int day = isoField(input, 8, 10);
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
     * Separators consume one byte and parsed weekdays do not constrain the date.
     */
    public static Date parseFormatted(final String str, final String fmt) {
        final String input;
        final String format;
        try {
            input = streamBytes(str);
            format = streamBytes(fmt);
        } catch (final CharacterCodingException e) {
            return failedExtraction();
        }
        int pos = 0;
        while ( pos < input.length() && (input.charAt(pos) == ' '
                || (input.charAt(pos) >= '\t' && input.charAt(pos) <= '\r')) ) {
            ++pos;
        }
        if ( pos == input.length() ) {
            return failedExtraction();
        }

        int year = 1400, month = 1, day = 1, ordinal = 0;
        for ( int i = 0; i < format.length() && pos < input.length(); ++i ) {
            if ( format.charAt(i) != '%' ) {
                ++pos;
                continue;
            }
            if ( ++i == format.length() ) {
                break;
            }
            final char token = format.charAt(i);
            switch ( token ) {
                case '%' -> ++pos;
                case 'a', 'A', 'b', 'B' -> {
                    final String[] names = switch ( token ) {
                        case 'a' -> Names.SHORT_WEEKDAYS;
                        case 'A' -> Names.WEEKDAYS;
                        case 'b' -> Names.SHORT_MONTHS;
                        default -> Names.MONTHS;
                    };
                    final char initial = Character.toUpperCase(input.charAt(pos));
                    int index = 0;
                    while ( index < names.length && (names[index].isEmpty() || names[index].charAt(0) != initial
                            || !input.regionMatches(true, pos, names[index], 0, names[index].length())) ) {
                        ++index;
                    }
                    if ( index == names.length ) {
                        return matchSpecial(input, pos).date();
                    }
                    pos += names[index].length();
                    if ( token == 'b' || token == 'B' ) {
                        month = index + 1;
                    }
                }
                case 'Y', 'y', 'm', 'd', 'e', 'j' -> {
                    final int width = token == 'Y' ? 4 : token == 'j' ? 3 : 2;
                    final int start = pos;
                    int value = 0;
                    while ( pos - start < width && pos < input.length() ) {
                        final char digit = input.charAt(pos);
                        if ( digit >= '0' && digit <= '9' ) {
                            value = 10 * value + digit - '0';
                        } else if ( token == 'e' && digit == ' ' ) {
                            value *= 10;
                        } else {
                            break;
                        }
                        ++pos;
                    }
                    if ( pos - start != width ) {
                        // Boost 1.92 format_date_parser.hpp:44-77,408-418 adds 2000
                        // even to -1. The special-value matcher consumes a partial prefix.
                        final SpecialMatch match = matchSpecial(input, start);
                        if ( token != 'y' || match.name() != null ) {
                            return match.date();
                        }
                        pos = Math.max(pos, match.end());
                        value = -1;
                    }
                    // Boost checks each field before the next one can overwrite it.
                    switch ( token ) {
                        case 'Y' -> {
                            if ( value < 1400 ) {
                                return failedExtraction();
                            }
                            year = value;
                        }
                        case 'y' -> year = 2000 + value;
                        case 'm' -> {
                            if ( value < 1 || value > 12 ) {
                                return failedExtraction();
                            }
                            month = value;
                        }
                        case 'd', 'e' -> {
                            if ( value < 1 || value > 31 ) {
                                return failedExtraction();
                            }
                            day = value;
                        }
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
        if ( ordinal > 0 ) {
            // Boost starts at the previous December 31, which must itself be representable.
            if ( year == 1400 ) {
                return failedExtraction();
            }
            return fromGregorian(LocalDate.of(year - 1, 12, 31), ordinal);
        }
        final LocalDate first = LocalDate.of(year, month, 1);
        if ( day > first.lengthOfMonth() ) {
            return failedExtraction();
        }
        return fromGregorian(first, day - 1);
    }

    // Give every UTF-8 byte one unsigned char position. Strict encoding prevents
    // an unpaired surrogate from becoming a literal '?' separator.
    private static String streamBytes(final String text) throws CharacterCodingException {
        for ( int i = 0; i < text.length(); ++i ) {
            if ( text.charAt(i) > 127 ) {
                return StandardCharsets.ISO_8859_1.decode(
                        StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text))).toString();
            }
        }
        return text;
    }

    private static final long EPOCH_1901 = LocalDate.of(1901, 1, 1).toEpochDay();

    private static Date fromGregorian(final LocalDate base, final int days) {
        // Date.add checks even serial zero, which the Java constructor treats as null.
        return Date.minDate().add((int) (base.toEpochDay() - EPOCH_1901) + days);
    }

    private static final String[] SPECIAL_NAMES = {
        "not-a-date-time", "+infinity", "-infinity", "minimum-date-time", "maximum-date-time"
    };

    // Boost 1.92 string_parse_tree.hpp:169-232 retains the longest prefix on failure.
    private static SpecialMatch matchSpecial(final String input, final int start) {
        int end = start;
        for ( final String name : SPECIAL_NAMES ) {
            int n = 0;
            while ( n < name.length() && input.regionMatches(true, start + n, name, n, 1) ) {
                ++n;
            }
            if ( n == name.length() ) {
                return new SpecialMatch(start + n, name);
            }
            end = Math.max(end, start + n);
        }
        return new SpecialMatch(end, null);
    }

    private record SpecialMatch(int end, String name) {
        Date date() {
            // Date.add(int) uses the 32-bit day offsets of the macOS QuantLib reference.
            return switch ( name ) {
                case "-infinity" -> Date.minDate();
                case "+infinity" -> Date.minDate().add(-1);
                case "minimum-date-time" -> fromGregorian(LocalDate.of(1400, 1, 1), 0);
                case "maximum-date-time" -> fromGregorian(LocalDate.of(9999, 12, 31), 0);
                case null, default -> failedExtraction();
            };
        }
    }

    private static Date failedExtraction() {
        // Boost leaves a not-a-date-time value. Its day difference narrowed
        // to the 32-bit Date::serial_type of that build is -2, so the range check reports 365.
        return Date.minDate().add(-2);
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
