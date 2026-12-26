/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2026 Kyrylo Protsenko

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static org.jquantlib.util.DataFormatters.fixed;

/**
 * Ibor coupon of an irregular period. It fixes on a combination of the indexes that a {@link StubIndexSelection}
 * chooses.
 *
 * <p>C++: {@code StubIborCoupon}, v1.44.1 {@code ql/cashflows/stubiborcoupon.{hpp,cpp}}.
 */
public class StubIborCoupon extends IborCoupon {

    private final StubIndexSelection stubIndexSelection_;
    private final WeightedIndex weightedIndex_;

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, 1.0);
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, 0.0);
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, spread, new Date(),
                new Date());
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread, final Date refPeriodStart, final Date refPeriodEnd) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, spread, refPeriodStart,
                refPeriodEnd, new DayCounter());
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread, final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, false);
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread, final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, isInArrears, new Date());
    }

    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread, final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears, final Date exCouponDate) {
        this(paymentDate, nominal, startDate, endDate, fixingDays, stubIndexSelection, gearing, spread, refPeriodStart,
                refPeriodEnd, dayCounter, isInArrears, exCouponDate, BusinessDayConvention.Preceding);
    }

    /** @param isInArrears must be {@code false}: the candidates start their rates at the start of the coupon */
    public StubIborCoupon(final Date paymentDate, final double nominal, final Date startDate, final Date endDate,
            final int fixingDays, final StubIndexSelection stubIndexSelection, final double gearing,
            final double spread, final Date refPeriodStart, final Date refPeriodEnd, final DayCounter dayCounter,
            final boolean isInArrears, final Date exCouponDate, final BusinessDayConvention fixingConvention) {
        super(paymentDate, nominal, startDate, endDate, fixingDays,
                makeStubIndex(stubIndexSelection, startDate, endDate, fixingDays, isInArrears, fixingConvention, gearing),
                gearing, spread, refPeriodStart, refPeriodEnd, dayCounter, isInArrears, exCouponDate,
                fixingConvention);
        this.stubIndexSelection_ = stubIndexSelection;
        this.weightedIndex_ = (WeightedIndex) iborIndex();

        try {
            // The chosen indexes can have a different fixing calendar from the first candidate.
            for ( final WeightedIndex.Component component : weightedIndex_.components() ) {
                QL.require(component.index().valueDate(fixingDate()).equals(accrualStartDate()),
                        component.index().name() + " value date for the coupon fixing date " + fixingDate()
                                + " does not match accrual start date " + accrualStartDate());
            }
        } catch ( final RuntimeException | Error failure ) {
            // Both observers unwind in QuantLib v1.44.1 (ql/patterns/observable.hpp:232-235).
            unregisterWithAll();
            weightedIndex_.detach();
            throw failure;
        }
    }

    public StubIndexSelection stubIndexSelection() {
        return stubIndexSelection_;
    }

    /** The fixing of the weighted index. It covers the periods of the indexes, also with a pricer of par coupons. */
    @Override
    public double indexFixing() {
        return weightedIndex_.fixing(fixingDate());
    }

    /** Whether every chosen index has fixed. */
    @Override
    public boolean hasFixed() {
        final Date today = new org.jquantlib.Settings().evaluationDate();
        final Date fixingDate = fixingDate();
        if ( fixingDate.gt(today) ) {
            return false;
        }
        if ( fixingDate.lt(today) || new org.jquantlib.Settings().isEnforcesTodaysHistoricFixings() ) {
            return true;
        }
        return weightedIndex_.components().stream().allMatch(c -> c.index().hasHistoricalFixing(fixingDate));
    }

    private static WeightedIndex makeStubIndex(final StubIndexSelection selection, final Date startDate,
            final Date endDate, final int fixingDays, final boolean isInArrears,
            final BusinessDayConvention fixingConvention, final double gearing) {
        QL.require(!selection.empty(), "StubIborCoupon requires a non-empty stub index selection");
        QL.require(!isInArrears, "stub index selection is not supported for in-arrears coupons");
        final Date fixingDate = selection.indices().get(0).fixingCalendar()
                .advance(startDate, -fixingDays, TimeUnit.Days, fixingConvention);
        final List< WeightedIndex.Component > components = selectComponents(selection, fixingDate, startDate, endDate);
        // Component errors take precedence, but a rejected coupon must leave no index subscriptions.
        final Period tenor = WeightedIndex.checkedTenor(components);
        QL.require(gearing != 0, "Null gearing not allowed");
        return new WeightedIndex(components, tenor);
    }

    private record Candidate(Date maturity, IborIndex index) {
    }

    private static List< WeightedIndex.Component > selectComponents(final StubIndexSelection selection,
            final Date fixingDate, final Date startDate, final Date endDate) {
        final List< Candidate > candidates = new ArrayList<>();
        for ( final IborIndex index : selection.indices() ) {
            final Date valueDate = index.valueDate(fixingDate);
            QL.require(valueDate.equals(startDate), index.name() + " value date " + valueDate
                    + " does not match accrual start date " + startDate);
            candidates.add(new Candidate(index.maturityDate(valueDate), index));
        }
        candidates.sort(Comparator.comparing(Candidate::maturity));
        for ( int i = 1; i < candidates.size(); ++i ) {
            final Date maturity = candidates.get(i).maturity();
            QL.require(candidates.get(i - 1).maturity().lt(maturity), "duplicate candidate index maturity " + maturity);
        }

        return switch ( selection.convention() ) {
        case ClosestIndex -> closest(candidates, endDate);
        case Interpolated -> interpolated(candidates, endDate);
        };
    }

    private static List< WeightedIndex.Component > closest(final List< Candidate > candidates, final Date endDate) {
        Candidate closest = candidates.get(0);
        for ( final Candidate candidate : candidates ) { // the shorter one of two equally close ones stays
            if ( Math.abs(candidate.maturity().sub(endDate)) < Math.abs(closest.maturity().sub(endDate)) ) {
                closest = candidate;
            }
        }
        return List.of(new WeightedIndex.Component(closest.index(), 1.0));
    }

    private static List< WeightedIndex.Component > interpolated(final List< Candidate > candidates,
            final Date endDate) {
        int i = 0;
        while ( i < candidates.size() && candidates.get(i).maturity().lt(endDate) ) {
            ++i;
        }
        if ( i < candidates.size() && candidates.get(i).maturity().equals(endDate) ) {
            return List.of(new WeightedIndex.Component(candidates.get(i).index(), 1.0));
        }
        QL.require(i > 0 && i < candidates.size(),
                "index maturities do not bracket irregular coupon end date " + endDate);
        final Candidate shorter = candidates.get(i - 1);
        final Candidate longer = candidates.get(i);
        final double weight =
                (double) endDate.sub(shorter.maturity()) / (double) longer.maturity().sub(shorter.maturity());
        return List.of(new WeightedIndex.Component(shorter.index(), 1.0 - weight),
                new WeightedIndex.Component(longer.index(), weight));
    }

    //
    // implements PolymorphicVisitable
    //

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< StubIborCoupon > v = (pv != null) ? pv.visitor(StubIborCoupon.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            super.accept(pv);
        }
    }

    /**
     * Linear combination of Ibor indexes with fixed weights. It has neither fixings nor a forecast curve of its own:
     * both are those of its components. They share all conventions and differ only in their tenors.
     */
    public static class WeightedIndex extends IborIndex {

        /** An index and its weight in the fixing. */
        public record Component(IborIndex index, double weight) {
        }

        private final List< Component > components_;
        private final String name_;

        public WeightedIndex(final List< Component > components) {
            this(components, checkedTenor(components));
        }

        private WeightedIndex(final List< Component > components, final Period tenor) {
            super("Weighted", tenor, first(components).fixingDays(), first(components).currency(),
                    first(components).fixingCalendar(), first(components).businessDayConvention(),
                    first(components).endOfMonth(), first(components).dayCounter());
            this.components_ = List.copyOf(components);

            for ( final Component component : components_ ) {
                component.index().addObserver(this);
            }

            this.name_ = components_.stream().map(c -> c.index().name() + "(" + fixed(c.weight(), 4) + ")")
                    .collect(Collectors.joining(" + "));
            IndexManager.getInstance().notifier(name_).addObserver(this);
        }

        private void detach() {
            IndexManager.getInstance().notifier(name_).deleteObserver(this);
            for ( final Component component : components_ ) {
                component.index().deleteObserver(this);
            }
            forwardingTermStructure().deleteObserver(this);
            IndexManager.getInstance().notifier(super.name()).deleteObserver(this);
            new org.jquantlib.Settings().evaluationDate().deleteObserver(this);
        }

        // The base constructor subscribes to the evaluation date and fixing history.
        private static Period checkedTenor(final List< Component > components) {
            final Period tenor = longestTenor(components);
            final IborIndex first = first(components);
            for ( final Component component : components ) {
                final IborIndex index = component.index();
                QL.require(index.fixingDays() == first.fixingDays(), index.name() + " fixing days ("
                        + index.fixingDays() + ") do not match " + first.name() + " (" + first.fixingDays() + ")");
                QL.require(Calendar.eq(index.fixingCalendar(), first.fixingCalendar()),
                        index.name() + " fixing calendar does not match " + first.name());
                QL.require(index.dayCounter().equals(first.dayCounter()),
                        index.name() + " day counter does not match " + first.name());
                QL.require(index.currency().equals(first.currency()),
                        index.name() + " currency does not match " + first.name());
            }
            return tenor;
        }

        private static IborIndex first(final List< Component > components) {
            QL.require(!components.isEmpty(), "no components given for weighted index");
            return components.get(0).index();
        }

        private static Period longestTenor(final List< Component > components) {
            Period longest = first(components).tenor();
            for ( final Component component : components ) {
                if ( longest.lt(component.index().tenor()) ) {
                    longest = component.index().tenor();
                }
            }
            return longest;
        }

        /** The names of the components with their weights; the base class does not know them when it is built. */
        @Override
        public String name() {
            return name_ == null ? super.name() : name_;
        }

        /** The maturity of the longest component. */
        @Override
        public Date maturityDate(final Date valueDate) {
            Date maturity = Date.minDate();
            for ( final Component component : components_ ) {
                maturity = Date.max(maturity, component.index().maturityDate(valueDate));
            }
            return maturity;
        }

        /** The combined fixings; a component that has already fixed on the evaluation date gives that fixing. */
        @Override
        protected double forecastFixing(final Date fixingDate) {
            double fixing = 0.0;
            for ( final Component component : components_ ) {
                fixing += component.weight() * component.index().fixing(fixingDate, false);
            }
            return fixing;
        }

        /** The combined stored fixings, or {@link Constants#NULL_REAL} if one of them is missing. */
        @Override
        public double pastFixing(final Date fixingDate) {
            double fixing = 0.0;
            for ( final Component component : components_ ) {
                final double componentFixing = component.index().pastFixing(fixingDate);
                if ( componentFixing == Constants.NULL_REAL ) {
                    return Constants.NULL_REAL;
                }
                fixing += component.weight() * componentFixing;
            }
            return fixing;
        }

        @Override
        public boolean allowsNativeFixings() {
            return false;
        }

        /** Refused: a combination has no curve of its own. Give the components other curves instead. */
        @Override
        public Handle< IborIndex > clone(final Handle< YieldTermStructure > h) {
            throw new LibraryException("StubIborCoupon::WeightedIndex cannot be relinked to a single forwarding curve; "
                    + "relink its components instead");
        }

        public List< Component > components() {
            return components_;
        }
    }

}
