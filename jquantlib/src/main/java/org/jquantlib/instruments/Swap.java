/*
Copyright (C) 2008 Praneet Tiwari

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
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2006 Ferdinando Ametrano
 Copyright (C) 2007, 2008 StatPro Italia srl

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

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.Date;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Interest rate swap
 * <p>
 * The cash flows belonging to the first leg are paid; the ones belonging to the second leg are received.
 *
 * @author Praneet Tiwari
 * @category instruments
 */
public class Swap extends Instrument {

    protected List< Leg > legs;
    protected double[] payer;
    protected double[] legNPV;
    protected double[] legBPS;

    /**
     * Per-leg discount factor at the leg's start date. Phase 2q L0 A.2 align — mirrors C++ v1.42.1
     * {@code Swap::startDiscounts_} ({@code ql/instruments/swap.hpp:137}).
     */
    protected double[] startDiscounts;

    /**
     * Per-leg discount factor at the leg's maturity date. Phase 2q L0 A.2 align — mirrors C++ v1.42.1
     * {@code Swap::endDiscounts_} ({@code ql/instruments/swap.hpp:137}).
     */
    protected double[] endDiscounts;

    /** Discount factor at the date the npv refers to. */
    protected double npvDateDiscount;

    //
    // public constructors
    //

    public Swap(final Leg firstLeg, final Leg secondLeg) {

        this.legs = new ArrayList<>();
        this.payer = new double[2];
        this.legNPV = new double[2];
        this.legBPS = new double[2];
        this.startDiscounts = new double[2];
        this.endDiscounts = new double[2];
        legs.add(copy(firstLeg));
        legs.add(copy(secondLeg));
        payer[0] = -1.0;
        payer[1] = +1.0;

        for ( int i = 0; i < legs.size(); i++ ) {
            for ( final CashFlow item : legs.get(i) ) {
                item.addObserver(this);
            }
        }
    }

    public Swap(final List< Leg > legs, final boolean[] payer) {

        QL.require(payer.length == legs.size(),
                "size mismatch between payer (" + payer.length + ") and legs (" + legs.size() + ")");
        this.legs = new ArrayList<>();
        for ( final Leg leg : legs ) {
            this.legs.add(copy(leg));
        }
        this.payer = new double[legs.size()];
        Arrays.fill(this.payer, 1.0);
        this.legNPV = new double[legs.size()];
        this.legBPS = new double[legs.size()];
        this.startDiscounts = new double[legs.size()];
        this.endDiscounts = new double[legs.size()];

        for ( int j = 0; j < this.legs.size(); j++ ) {
            if ( payer[j] ) {
                this.payer[j] = -1.0;
            }
            for ( final CashFlow item : this.legs.get(j) ) {
                item.addObserver(this);
            }
        }
    }

    private static Leg copy(final Leg leg) {
        final Leg result = new Leg(leg.size());
        result.addAll(leg);
        return result;
    }

    //
    // protected constructors
    //

    protected Swap(final int legs) {
        this.legs = new ArrayList<>();
        this.payer = new double[legs];
        this.legNPV = new double[legs];
        this.legBPS = new double[legs];
        this.startDiscounts = new double[legs];
        this.endDiscounts = new double[legs];
    }

    //
    // public methods
    //

    private void requireLeg(final int j) {
        if ( !(j >= 0 && j < legs.size()) ) {
            throw new LibraryException("leg# " + j + " doesn't exist!");
        }
    }

    /**
     * Returns the BPS of leg {@code j}. Mirrors C++ v1.42.1 ql/instruments/swap.hpp Swap::legBPS(Size j) const.
     */
    public /*@Real*/ double legBPS(final int j) /* @ReadOnly */ {
        requireLeg(j);
        calculate();
        QL.require(legBPS[j] != Constants.NULL_REAL, "result not available");
        return legBPS[j];
    }

    /**
     * Returns the NPV of leg {@code j}. Mirrors C++ v1.42.1 ql/instruments/swap.hpp Swap::legNPV(Size j) const.
     */
    public /*@Real*/ double legNPV(final int j) /* @ReadOnly */ {
        requireLeg(j);
        calculate();
        QL.require(legNPV[j] != Constants.NULL_REAL, "result not available");
        return legNPV[j];
    }

    /**
     * Returns the discount factor at the start date of leg {@code j}. Mirrors C++ v1.42.1
     * {@code Swap::startDiscounts(Size j) const} ({@code ql/instruments/swap.hpp:94}).
     *
     * <p>Phase 2q L0 A.2 align.
     */
    public /*@DiscountFactor*/ double startDiscounts(final int j) /* @ReadOnly */ {
        requireLeg(j);
        calculate();
        QL.require(startDiscounts[j] != Constants.NULL_REAL, "result not available");
        return startDiscounts[j];
    }

    /**
     * Returns the discount factor at the maturity date of leg {@code j}. Mirrors C++ v1.42.1
     * {@code Swap::endDiscounts(Size j) const} ({@code ql/instruments/swap.hpp:100}).
     *
     * <p>Phase 2q L0 A.2 align.
     */
    public /*@DiscountFactor*/ double endDiscounts(final int j) /* @ReadOnly */ {
        requireLeg(j);
        calculate();
        QL.require(endDiscounts[j] != Constants.NULL_REAL, "result not available");
        return endDiscounts[j];
    }

    /** The discount factor at the date the npv refers to. */
    public /*@DiscountFactor*/ double npvDateDiscount() /* @ReadOnly */ {
        calculate();
        QL.require(npvDateDiscount != Constants.NULL_REAL, "result not available");
        return npvDateDiscount;
    }

    public Date startDate() /* @ReadOnly */ {
        QL.require(legs.size() > 0, "no legs given");
        Date d = CashFlows.getInstance().startDate(this.legs.get(0));
        for ( int j = 1; j < this.legs.size(); j++ ) {
            d = Date.min(d, CashFlows.getInstance().startDate(this.legs.get(j)));
        }
        return d;
    }

    public Date maturityDate() /* @ReadOnly */ {
        QL.require(legs.size() > 0, "no legs given");
        Date d = CashFlows.getInstance().maturityDate(this.legs.get(0));
        for ( int j = 1; j < this.legs.size(); j++ ) {
            d = Date.max(d, CashFlows.getInstance().maturityDate(this.legs.get(j)));
        }
        return d;
    }

    /**
     * Returns leg {@code j} of this swap. Mirrors C++ v1.42.1 {@code Swap::leg(Size j)}
     * ({@code ql/instruments/swap.hpp:160}).
     */
    public Leg leg(final int j) /* @ReadOnly */ {
        requireLeg(j);
        return legs.get(j);
    }

    public int numberOfLegs() {
        return legs.size();
    }

    public List< Leg > legs() {
        return Collections.unmodifiableList(legs);
    }

    /** whether leg {@code j} is paid */
    public boolean payer(final int j) {
        QL.require(j < legs.size(), "leg #" + j + " doesn't exist!");
        return payer[j] < 0.0;
    }

    //
    // overrides Instrument
    //

    @Override
    public void deepUpdate() {
        for ( final Leg leg : legs ) {
            for ( final CashFlow cf : leg ) {
                if ( cf instanceof final Observer o ) {
                    o.deepUpdate();
                }
            }
        }
        update();
    }

    @Override
    public boolean isExpired() /* @ReadOnly */ {
        final Date today = new Settings().evaluationDate();
        for ( int i = 0; i < legs.size(); i++ ) {
            for ( final CashFlow item : legs.get(i) ) {
                if ( !item.hasOccurred(today) ) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    protected void setupExpired() /* @ReadOnly */ {
        super.setupExpired();
        Arrays.fill(legBPS, 0.0);
        Arrays.fill(legNPV, 0.0);
        if ( startDiscounts != null ) {
            Arrays.fill(startDiscounts, 0.0);
        }
        if ( endDiscounts != null ) {
            Arrays.fill(endDiscounts, 0.0);
        }
        npvDateDiscount = 0.0;
    }

    @Override
    public void setupArguments(final PricingEngine.Arguments arguments) /* @ReadOnly */ {
        QL.require(arguments instanceof Swap.ArgumentsImpl, "wrong argument type");
        final Swap.ArgumentsImpl a = (Swap.ArgumentsImpl) arguments;
        a.legs = legs;
        a.payer = payer;
    }

    @Override
    public void fetchResults(final PricingEngine.Results results) /* @ReadOnly */ {
        super.fetchResults(results);

        QL.require(results instanceof Swap.ResultsImpl, "wrong result type");
        final Swap.ResultsImpl r = (Swap.ResultsImpl) results;
        // copies, because the engine keeps its results and uses them again for its next swap
        if ( r.legNPV.length > 0 ) {
            QL.require(r.legNPV.length == legNPV.length, "wrong number of leg NPV returned");
            legNPV = r.legNPV.clone();
        } else {
            Arrays.fill(legNPV, Constants.NULL_REAL);
        }

        if ( r.legBPS.length > 0 ) {
            QL.require(r.legBPS.length == legBPS.length, "wrong number of leg BPS returned");
            legBPS = r.legBPS.clone();
        } else {
            Arrays.fill(legBPS, Constants.NULL_REAL);
        }

        if ( r.startDiscounts.length > 0 ) {
            QL.require(r.startDiscounts.length == startDiscounts.length, "wrong number of leg start discounts returned");
            startDiscounts = r.startDiscounts.clone();
        } else {
            Arrays.fill(startDiscounts, Constants.NULL_REAL);
        }

        if ( r.endDiscounts.length > 0 ) {
            QL.require(r.endDiscounts.length == endDiscounts.length, "wrong number of leg end discounts returned");
            endDiscounts = r.endDiscounts.clone();
        } else {
            Arrays.fill(endDiscounts, Constants.NULL_REAL);
        }

        npvDateDiscount = r.npvDateDiscount;
    }

    //
    // public inner interfaces
    //

    /**
     * Basic swap arguments
     *
     * @author Richard Gomes
     */
    public interface Arguments extends Instrument.Arguments { /* marking interface */
    }

    /**
     * Basic swap results
     *
     * @author Richard Gomes
     */
    public interface Results extends Instrument.Results { /* marking interface */
    }

    //
    // public inner classes
    //

    static public class ArgumentsImpl implements Swap.Arguments {
        public List< Leg > legs;
        public double[] payer;

        @Override
        public void validate() /* @ReadOnly */ {
            QL.require(legs.size() == payer.length, "number of legs and multipliers differ");
        }
    }

    static public class ResultsImpl extends Instrument.ResultsImpl implements Swap.Results {

        private static final double[] NOT_PROVIDED = new double[0];

        /** Empty, as the other arrays, unless the engine gives it. */
        public double[] legNPV = NOT_PROVIDED;
        public double[] legBPS = NOT_PROVIDED;

        /**
         * Per-leg discount factor at the leg's start date. Populated by {@code DiscountingSwapEngine}. Mirrors C++
         * v1.42.1 {@code Swap::results::startDiscounts} ({@code ql/instruments/swap.hpp:153}).
         *
         * <p>Phase 2q L0 A.2 align.
         */
        public double[] startDiscounts = NOT_PROVIDED;

        /**
         * Per-leg discount factor at the leg's maturity date. Populated by {@code DiscountingSwapEngine}. Mirrors C++
         * v1.42.1 {@code Swap::results::endDiscounts} ({@code ql/instruments/swap.hpp:153}).
         *
         * <p>Phase 2q L0 A.2 align.
         */
        public double[] endDiscounts = NOT_PROVIDED;

        /** Discount factor at the date the npv refers to; {@code NULL_REAL} if the engine does not give it. */
        public double npvDateDiscount = Constants.NULL_REAL;

        @Override
        public void reset() {
            super.reset();
            npvDateDiscount = Constants.NULL_REAL;
            legNPV = NOT_PROVIDED;
            legBPS = NOT_PROVIDED;
            startDiscounts = NOT_PROVIDED;
            endDiscounts = NOT_PROVIDED;
        }
    }

    static public class EngineImpl extends GenericEngine< Swap.Arguments, Swap.Results > {

        protected EngineImpl() {
            super(new ArgumentsImpl(), new ResultsImpl());
        }

        @Override
        public void calculate() /* @ReadOnly */ {
            // nothing
        }
    }

}
