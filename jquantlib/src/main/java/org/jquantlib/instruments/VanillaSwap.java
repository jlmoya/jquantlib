/*
Copyright (C) 2009 John Martin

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

/*
 Copyright (C) 2006, 2008 Ferdinando Ametrano
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006, 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */
package org.jquantlib.instruments;

import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Schedule;

/**
 * Plain-vanilla swap
 *
 * @author Richard Gomes
 * @category instruments
 */
public class VanillaSwap extends FixedVsFloatingSwap {

    public VanillaSwap(final Type type, final /*@Real*/ double nominal, final Schedule fixedSchedule,
            final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount, final Schedule floatSchedule,
            final IborIndex iborIndex, final /*@Spread*/ double spread, final DayCounter floatingDayCount) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, floatSchedule, iborIndex, spread, floatingDayCount,
                null);
    }

    /**
     * @param paymentConvention the convention for payment dates; {@code null} means the convention of the floating
     *                          schedule
     */
    public VanillaSwap(final Type type, final /*@Real*/ double nominal, final Schedule fixedSchedule,
            final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount, final Schedule floatSchedule,
            final IborIndex iborIndex, final /*@Spread*/ double spread, final DayCounter floatingDayCount,
            final BusinessDayConvention paymentConvention) {
        this(type, nominal, fixedSchedule, fixedRate, fixedDayCount, floatSchedule, iborIndex, spread, floatingDayCount,
                paymentConvention, null);
    }

    /**
     * @param useIndexedCoupons see {@link IborLeg#withIndexedCoupons}
     */
    public VanillaSwap(final Type type, final /*@Real*/ double nominal, final Schedule fixedSchedule,
            final /*@Rate*/ double fixedRate, final DayCounter fixedDayCount, final Schedule floatSchedule,
            final IborIndex iborIndex, final /*@Spread*/ double spread, final DayCounter floatingDayCount,
            final BusinessDayConvention paymentConvention, final Boolean useIndexedCoupons) {
        super(type, new double[] { nominal }, fixedSchedule, fixedRate, fixedDayCount, new double[] { nominal },
                floatSchedule, iborIndex, spread, floatingDayCount, paymentConvention);

        setFloatingLeg(new IborLeg(floatingSchedule(), iborIndex()).withNotionals(nominal)
                .withPaymentDayCounter(floatingDayCount()).withPaymentAdjustment(paymentConvention())
                .withSpreads(spread()).withIndexedCoupons(useIndexedCoupons)
                .Leg());
    }

    @Override
    protected void setupFloatingArguments(final ArgumentsImpl args) /* @ReadOnly */ {
        setupFloatingCoupons(args);
    }

    @Override
    public String toString() {
        return type().toString();
    }

    //
    // inner public enums
    //

    public enum Type {
        Receiver(-1), Payer(1);

        private final int enumValue;

        Type(final int frequency) {
            this.enumValue = frequency;
        }

        static public Type valueOf(final int value) {
            switch ( value ) {
            case -1:
                return Type.Receiver;
            case 1:
                return Type.Payer;
            default:
                throw new LibraryException("value must be one of -1, 1");
            }
        }

        public int toInteger() {
            return this.enumValue;
        }
    }

}
