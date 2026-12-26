/*
 Copyright (C) 2007 Ueli Hofstetter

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
 Copyright (C) 2001, 2002, 2003 Sadruddin Rejeb
 Copyright (C) 2006 Ferdinando Ametrano
 Copyright (C) 2006 Francois du Vignaud
 Copyright (C) 2006, 2007 StatPro Italia srl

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
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.InterestRateIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.Derivative;
import org.jquantlib.math.solvers1D.NewtonSafe;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.util.DataFormatters;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for cap-like instruments
 *
 * <p>Mirrors C++ v1.42.1 ql/instruments/capfloor.{hpp,cpp} except that the
 * Java {@code termStructure} carryover field is preserved on the public constructors so older call-sites continue to
 * compile. v1.42.1 dropped the curve from the {@code CapFloor} constructor; the curve travels through the engine
 * instead. The Java retained field is unused by {@link #setupArguments(PricingEngine.Arguments)} and is purely an
 * observation point preserved from earlier JQuantLib API.
 *
 * <p>Phase 2e WI-2 ports {@link #setupArguments(PricingEngine.Arguments)},
 * {@link #fetchResults(PricingEngine.Results)}, and {@link #performCalculations()} verbatim from caphelper.cpp lines
 * 210-269, plus the inner {@link Arguments}/{@link Results}/{@link Engine} types, so that {@link Instrument#NPV()}
 * dispatches through the engine.
 *
 * <p>Phase 5e.5b-CFC-d-48 ports {@link #impliedVolatility} +
 * {@link ImpliedCapVolHelper} from capfloor.cpp lines 37-108 and 323-340.
 *
 * @author Ueli Hofstetter
 * @category instruments
 */
public class CapFloor extends Instrument {

    private final Type type_;

    private final Leg floatingLeg_;
    private final List</*@Rate*/ Double > capRates_;
    private final List</*@Rate*/ Double > floorRates_;

    /** The curve that is observed but not used, if one was given; an observable does not keep itself alive. */
    private Handle< YieldTermStructure > termStructure_;

    /** The rates of the last caplet or floorlet given are used for the ones that follow. */
    public CapFloor(final CapFloor.Type type, final Leg floatingLeg, final List</*@Rate*/ Double > capRates,
            final List</*@Rate*/ Double > floorRates) {
        this.type_ = type;
        this.floatingLeg_ = floatingLeg;
        this.capRates_ = capRates == null ? new ArrayList<>() : new ArrayList<>(capRates);
        this.floorRates_ = floorRates == null ? new ArrayList<>() : new ArrayList<>(floorRates);

        if ( type_ == Type.Cap || type_ == Type.Collar ) {
            QL.require(!capRates_.isEmpty(), "no cap rates given");
            fill(capRates_);
        }
        if ( type_ == Type.Floor || type_ == Type.Collar ) {
            QL.require(!floorRates_.isEmpty(), "no floor rates given");
            fill(floorRates_);
        }
        for ( final CashFlow cashFlow : floatingLeg_ ) {
            cashFlow.addObserver(this);
        }
    }

    /** A cap or a floor; a collar needs two lists of rates. */
    public CapFloor(final Type type, final Leg floatingLeg, final List</*@Rate*/ Double > strikes) {
        this.type_ = type;
        this.floatingLeg_ = floatingLeg;
        this.capRates_ = new ArrayList<>();
        this.floorRates_ = new ArrayList<>();

        QL.require(!strikes.isEmpty(), "no strikes given");
        if ( type_ == Type.Cap ) {
            capRates_.addAll(strikes);
            fill(capRates_);
        } else if ( type_ == Type.Floor ) {
            floorRates_.addAll(strikes);
            fill(floorRates_);
        } else {
            throw new LibraryException("only Cap/Floor types allowed in this constructor");
        }
        for ( final CashFlow cashFlow : floatingLeg_ ) {
            cashFlow.addObserver(this);
        }
    }

    /** C++ has no such constructor: the curve belongs to the engine. */
    public CapFloor(final CapFloor.Type type, final Leg floatingLeg, final List</*@Rate*/ Double > capRates,
            final List</*@Rate*/ Double > floorRates, final Handle< YieldTermStructure > termStructure,
            final PricingEngine engine) {
        this(type, floatingLeg, capRates, floorRates);
        observe(termStructure, engine);
    }

    /** C++ has no such constructor: the curve belongs to the engine. */
    public CapFloor(final Type type, final Leg floatingLeg, final List</*@Rate*/ Double > strikes,
            final Handle< YieldTermStructure > termStructure, final PricingEngine engine) {
        this(type, floatingLeg, strikes);
        observe(termStructure, engine);
    }

    private void observe(final Handle< YieldTermStructure > termStructure, final PricingEngine engine) {
        if ( engine != null ) {
            setPricingEngine(engine);
        }
        termStructure_ = termStructure;
        if ( termStructure_ != null ) {
            termStructure_.addObserver(this);
        }
    }

    private void fill(final List</*@Rate*/ Double > rates) {
        while ( rates.size() < floatingLeg_.size() ) {
            rates.add(rates.get(rates.size() - 1));
        }
    }

    public Type type() {
        return type_;
    }

    public List</*@Rate*/ Double > capRates() {
        return capRates_;
    }

    public List</*@Rate*/ Double > floorRates() {
        return floorRates_;
    }

    public Leg floatingLeg() {
        return floatingLeg_;
    }

    public /*@Rate*/double atmRate(final YieldTermStructure discountCurve) {
        return CashFlows.atmRate(floatingLeg_, discountCurve, false, discountCurve.referenceDate(), null, null);
    }

    @Override
    public void deepUpdate() {
        for ( final CashFlow cf : floatingLeg_ ) {
            cf.deepUpdate();
        }
        update();
    }

    @Override
    public boolean isExpired() {
        for ( int i = floatingLeg_.size(); i > 0; --i ) {
            if ( !floatingLeg_.get(i - 1).hasOccurred(null, (Boolean) null) ) {
                return false;
            }
        }
        return true;
    }

    public Date startDate() {
        return CashFlows.getInstance().startDate(floatingLeg_);
    }

    public Date maturityDate() {
        return CashFlows.getInstance().maturityDate(floatingLeg_);
    }

    /** The last coupon, null if the last cash flow is not a floating-rate coupon. */
    public FloatingRateCoupon lastFloatingRateCoupon() {
        return floatingLeg_.get(floatingLeg_.size() - 1) instanceof final FloatingRateCoupon coupon ? coupon : null;
    }

    /** The i-th optionlet, counted from zero, as a cap, floor or collar with only one cash flow. */
    public CapFloor optionlet(final int i) {
        if ( !(i < floatingLeg_.size()) ) {
            throw new LibraryException(
                    DataFormatters.ordinal(i + 1) + " optionlet does not exist, only " + floatingLeg_.size());
        }
        final Leg cf = new Leg();
        cf.add(floatingLeg_.get(i));
        final List< Double > cap = new ArrayList<>();
        final List< Double > floor = new ArrayList<>();
        if ( type_ == Type.Cap || type_ == Type.Collar ) {
            cap.add(capRates_.get(i));
        }
        if ( type_ == Type.Floor || type_ == Type.Collar ) {
            floor.add(floorRates_.get(i));
        }
        return new CapFloor(type_, cf, cap, floor);
    }

    /**
     * Implied term volatility (full-arity overload).
     *
     * <p>Mirrors C++ {@code CapFloor::impliedVolatility(targetValue, disc,
     * guess, accuracy, maxEvaluations, minVol, maxVol, type, displacement)} — capfloor.cpp:323-340. Constructs an
     * internal pricing engine that shares a {@link SimpleQuote} for the volatility, then runs {@link NewtonSafe} on the
     * price-target residual until the engine NPV matches {@code targetValue} to within {@code accuracy}.
     *
     * <p>The {@link VolatilityType} parameter selects the formula: under
     * {@link VolatilityType#ShiftedLognormal} the helper uses {@link BlackCapFloorEngine} with the supplied
     * displacement; under {@link VolatilityType#Normal} it uses {@link BachelierCapFloorEngine} and ignores
     * {@code displacement}.
     */
    public /*@Volatility*/ double impliedVolatility(final /*@Real*/ double targetValue,
            final Handle< YieldTermStructure > d, final /*@Volatility*/ double guess, final /*@Real*/ double accuracy,
            final /*@NonNegative*/ int maxEvaluations, final /*@Volatility*/ double minVol,
            final /*@Volatility*/ double maxVol, final VolatilityType type, final /*@Real*/ double displacement) {
        QL.require(!isExpired(), "instrument expired");
        final ImpliedCapVolHelper f = new ImpliedCapVolHelper(this, d, targetValue, displacement, type);
        final NewtonSafe solver = new NewtonSafe();
        solver.setMaxEvaluations(maxEvaluations);
        return solver.solve(f, accuracy, guess, minVol, maxVol);
    }

    public double impliedVolatility(final double targetValue, final Handle< YieldTermStructure > d,
            final double guess, final double accuracy) {
        return impliedVolatility(targetValue, d, guess, accuracy, 100, 1.0e-7, 4.0, VolatilityType.ShiftedLognormal,
                0.0);
    }

    public double impliedVolatility(final double targetValue, final Handle< YieldTermStructure > d,
            final double guess, final double accuracy, final int maxEvaluations) {
        return impliedVolatility(targetValue, d, guess, accuracy, maxEvaluations, 1.0e-7, 4.0,
                VolatilityType.ShiftedLognormal, 0.0);
    }

    public double impliedVolatility(final double targetValue, final Handle< YieldTermStructure > d,
            final double guess, final double accuracy, final int maxEvaluations, final double minVol) {
        return impliedVolatility(targetValue, d, guess, accuracy, maxEvaluations, minVol, 4.0,
                VolatilityType.ShiftedLognormal, 0.0);
    }

    public double impliedVolatility(final double targetValue, final Handle< YieldTermStructure > d,
            final double guess, final double accuracy, final int maxEvaluations, final double minVol,
            final double maxVol, final VolatilityType type) {
        return impliedVolatility(targetValue, d, guess, accuracy, maxEvaluations, minVol, maxVol, type, 0.0);
    }

    //
    // implied volatility — mirrors C++ v1.42.1 capfloor.cpp lines 323-340
    // plus the anonymous-namespace ImpliedCapVolHelper (capfloor.cpp:37-108).
    //

    /** Convenience overload: defaults type = ShiftedLognormal, displacement = 0. */
    public /*@Volatility*/ double impliedVolatility(final /*@Real*/ double targetValue,
            final Handle< YieldTermStructure > d, final /*@Volatility*/ double guess, final /*@Real*/ double accuracy,
            final /*@NonNegative*/ int maxEvaluations, final /*@Volatility*/ double minVol,
            final /*@Volatility*/ double maxVol) {
        return impliedVolatility(targetValue, d, guess, accuracy, maxEvaluations, minVol, maxVol,
                VolatilityType.ShiftedLognormal, 0.0);
    }

    /**
     * Convenience overload mirroring the C++ default arguments (accuracy=1e-4, maxEvaluations=100, minVol=1e-7,
     * maxVol=4.0, type=ShiftedLognormal, displacement=0).
     */
    public /*@Volatility*/ double impliedVolatility(final /*@Real*/ double targetValue,
            final Handle< YieldTermStructure > d, final /*@Volatility*/ double guess) {
        return impliedVolatility(targetValue, d, guess, 1.0e-4, 100, 1.0e-7, 4.0, VolatilityType.ShiftedLognormal, 0.0);
    }

    /**
     * Mirrors C++ v1.42.1 capfloor.cpp lines 210-269.
     */
    @Override
    protected void setupArguments(final PricingEngine.Arguments args) {
        QL.require(args instanceof CapFloor.ArgumentsImpl, "wrong argument type");
        final CapFloor.ArgumentsImpl arguments = (CapFloor.ArgumentsImpl) args;

        final int n = floatingLeg_.size();

        arguments.startDates = new Date[n];
        arguments.fixingDates = new Date[n];
        arguments.endDates = new Date[n];
        arguments.accrualTimes = new double[n];
        arguments.forwards = new double[n];
        arguments.nominals = new double[n];
        arguments.gearings = new double[n];
        arguments.capRates = new double[n];
        arguments.floorRates = new double[n];
        arguments.spreads = new double[n];
        arguments.indexes = new InterestRateIndex[n];

        arguments.type = type_;

        final Date today = new Settings().evaluationDate();

        for ( int i = 0; i < n; ++i ) {
            final CashFlow cf = floatingLeg_.get(i);
            QL.require(cf instanceof FloatingRateCoupon, "non-FloatingRateCoupon given");
            final FloatingRateCoupon coupon = (FloatingRateCoupon) cf;
            arguments.startDates[i] = coupon.accrualStartDate();
            arguments.fixingDates[i] = coupon.fixingDate();
            arguments.endDates[i] = coupon.date();

            // this is passed explicitly for precision
            arguments.accrualTimes[i] = coupon.accrualPeriod();

            // this is passed explicitly for precision...
            if ( arguments.endDates[i].ge(today) ) { // ...but only if needed
                arguments.forwards[i] = coupon.adjustedFixing();
            } else {
                arguments.forwards[i] = Constants.NULL_REAL;
            }

            arguments.nominals[i] = coupon.nominal();
            arguments.indexes[i] = coupon.index();
            final double spread = coupon.spread();
            final double gearing = coupon.gearing();
            arguments.gearings[i] = gearing;
            arguments.spreads[i] = spread;

            if ( type_ == Type.Cap || type_ == Type.Collar ) {
                arguments.capRates[i] = (capRates_.get(i) - spread) / gearing;
            } else {
                arguments.capRates[i] = Constants.NULL_REAL;
            }

            if ( type_ == Type.Floor || type_ == Type.Collar ) {
                arguments.floorRates[i] = (floorRates_.get(i) - spread) / gearing;
            } else {
                arguments.floorRates[i] = Constants.NULL_REAL;
            }
        }
    }

    @Override
    protected void fetchResults(final PricingEngine.Results r) {
        super.fetchResults(r);
        // CapFloor only carries the inherited Instrument.value (= NPV).
        // No CapFloor-specific results beyond what Instrument.fetchResults
        // already extracts. Mirrors C++ CapFloor::results being empty.
    }

    //
    // overrides Instrument
    //

    public enum Type {Cap, Floor, Collar}

    /** Marking interface; mirrors C++ CapFloor::arguments base. */
    public interface Arguments extends Instrument.Arguments { /* marker */
    }

    //
    // public inner interfaces and classes — mirrors C++ CapFloor::arguments,
    // CapFloor::results, CapFloor::engine.
    //

    /** Marking interface; mirrors C++ CapFloor::results being empty. */
    public interface Results extends Instrument.Results { /* marker */
    }

    /**
     * Functor passed to the 1D solver inside {@link #impliedVolatility}.
     *
     * <p>Mirrors the C++ anonymous-namespace {@code ImpliedCapVolHelper}
     * (capfloor.cpp:37-108). The helper owns a {@link SimpleQuote} shared with an internal {@link BlackCapFloorEngine}
     * (ShiftedLognormal) or {@link BachelierCapFloorEngine} (Normal); each call to {@link #op(double)} sets the quote
     * to the trial volatility, triggers the engine, and returns {@code engineNPV - targetValue}. The derivative is the
     * {@code vega} of the engine.
     */
    private static final class ImpliedCapVolHelper implements Derivative {
        private final PricingEngine engine_;
        private final SimpleQuote vol_;
        private final /*@Real*/ double targetValue_;
        private final Instrument.ResultsImpl results_;

        ImpliedCapVolHelper(final CapFloor cap, final Handle< YieldTermStructure > discountCurve,
                final /*@Real*/ double targetValue, final /*@Real*/ double displacement, final VolatilityType type) {
            this.targetValue_ = targetValue;
            // Implausible starting value forces a recalculate on the first
            // op(x) call (mirrors C++ SimpleQuote(-1.0) sentinel).
            this.vol_ = new SimpleQuote(-1.0);
            final Handle< Quote > h = new Handle< Quote >(vol_);

            switch ( type ) {
            case ShiftedLognormal:
                this.engine_ = new BlackCapFloorEngine(discountCurve, h, new Actual365Fixed(), displacement);
                break;
            case Normal:
                this.engine_ = new BachelierCapFloorEngine(discountCurve, h, new Actual365Fixed());
                break;
            default:
                throw new LibraryException("unknown VolatilityType (" + type + ")");
            }

            cap.setupArguments(engine_.getArguments());
            this.results_ = (Instrument.ResultsImpl) engine_.getResults();
        }

        @Override
        public double op(final double x) {
            if ( x != vol_.value() ) {
                vol_.setValue(x);
                engine_.calculate();
            }
            return results_.value - targetValue_;
        }

        @Override
        public double derivative(final double x) {
            if ( x != vol_.value() ) {
                vol_.setValue(x);
                engine_.calculate();
            }
            final Object vega = results_.additionalResults().get("vega");
            QL.require(vega != null, "vega not provided");
            return (Double) vega;
        }
    }

    /**
     * What {@link CapFloor#setupArguments} gives to the engine. Mirrors C++ {@code CapFloor::arguments}.
     */
    static public class ArgumentsImpl implements CapFloor.Arguments {
        public CapFloor.Type type;
        public Date[] startDates;
        public Date[] fixingDates;
        public Date[] endDates;
        public double[] accrualTimes;
        public double[] capRates;
        public double[] floorRates;
        public double[] forwards;
        public double[] gearings;
        public double[] spreads;
        public double[] nominals;
        /**
         * Mirrors C++ {@code CapFloor::arguments::indexes}. Each element is the {@code InterestRateIndex} (typically
         * {@code IborIndex}) of the corresponding floating-rate coupon; populated by {@link CapFloor#setupArguments}.
         * May be {@code null} if the coupon carries no index.
         */
        public InterestRateIndex[] indexes;

        @Override
        public void validate() {
            require(endDates.length == startDates.length, "end dates", endDates);
            require(accrualTimes.length == startDates.length, "accrual times", accrualTimes);
            require(type == CapFloor.Type.Floor || capRates.length == startDates.length, "cap rates", capRates);
            require(type == CapFloor.Type.Cap || floorRates.length == startDates.length, "floor rates", floorRates);
            require(gearings.length == startDates.length, "gearings", gearings);
            require(spreads.length == startDates.length, "spreads", spreads);
            require(nominals.length == startDates.length, "nominals", nominals);
            require(forwards.length == startDates.length, "forwards", forwards);
        }

        private void require(final boolean condition, final String what, final Object array) {
            if ( !condition ) {
                throw new LibraryException("number of start dates (" + startDates.length
                        + ") different from that of " + what + " (" + java.lang.reflect.Array.getLength(array) + ")");
            }
        }
    }

    /**
     * Concrete results DTO. CapFloor inherits Instrument's value/error fields; this subclass exists only to give the
     * GenericEngine a concrete CapFloor.Results to instantiate.
     */
    static public class ResultsImpl extends Instrument.ResultsImpl implements CapFloor.Results {
    }

    /**
     * Base class for cap/floor pricing engines. Mirrors C++ CapFloor::engine = GenericEngine<CapFloor::arguments,
     * CapFloor::results>.
     */
    static public abstract class Engine extends GenericEngine< CapFloor.Arguments, CapFloor.Results > {
        protected Engine() {
            super(new CapFloor.ArgumentsImpl(), new CapFloor.ResultsImpl());
        }
    }
}
