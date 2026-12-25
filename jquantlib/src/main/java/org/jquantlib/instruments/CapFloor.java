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
import org.jquantlib.util.Observer;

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
    private final Handle< YieldTermStructure > termStructure_;
    private List</*@Rate*/ Double > capRates_;
    private List</*@Rate*/ Double > floorRates_;

    /** The rates of the last caplet or floorlet given are used for the ones that follow. */
    public CapFloor(final CapFloor.Type type, final Leg floatingLeg, final List</*@Rate*/ Double > capRates,
            final List</*@Rate*/ Double > floorRates) {
        this(type, floatingLeg, capRates, floorRates, null, null);
    }

    /** A cap or a floor; a collar needs two lists of rates. */
    public CapFloor(final Type type, final Leg floatingLeg, final List</*@Rate*/ Double > strikes) {
        this(type, floatingLeg, strikes, null, null);
    }

    public CapFloor(final CapFloor.Type type, final Leg floatingLeg, final List</*@Rate*/ Double > capRates,
            final List</*@Rate*/ Double > floorRates, final Handle< YieldTermStructure > termStructure,
            final PricingEngine engine) {

        this.type_ = type;
        this.floatingLeg_ = floatingLeg;
        this.capRates_ = capRates == null ? null : new ArrayList<>(capRates);
        this.floorRates_ = floorRates == null ? null : new ArrayList<>(floorRates);
        this.termStructure_ = termStructure;

        if ( engine != null ) {
            setPricingEngine(engine);
        }

        if ( type_ == Type.Cap || type_ == Type.Collar ) {
            QL.require(capRates_.size() > 0, "no cap rates given");
            while ( capRates_.size() < floatingLeg_.size() ) {
                capRates_.add(capRates_.get(capRates_.size() - 1));
            }
        }

        if ( type_ == Type.Floor || type_ == Type.Collar ) {
            QL.require(floorRates_.size() > 0, "no floor rates given");
            while ( floorRates_.size() < floatingLeg_.size() ) {
                floorRates_.add(floorRates_.get(floorRates_.size() - 1));
            }
        }

        final Date evaluationDate = new Settings().evaluationDate();
        for ( final CashFlow cashFlow : floatingLeg_ ) {
            cashFlow.addObserver(this);
        }

        // termStructure may be empty when callers pass the curve through
        // the engine instead (post-v1.42.1 style). Only register if non-null
        // to preserve historical observation points.
        if ( this.termStructure_ != null ) {
            this.termStructure_.addObserver(this);
        }
        evaluationDate.addObserver(this);
    }

    public CapFloor(final Type type, final Leg floatingLeg, final List</*@Rate*/ Double > strikes,
            final Handle< YieldTermStructure > termStructure, final PricingEngine engine) {

        this.type_ = type;
        this.floatingLeg_ = floatingLeg;
        this.termStructure_ = termStructure;

        if ( engine != null ) {
            setPricingEngine(engine);
        }

        QL.require(strikes.size() > 0, "no strikes given");
        if ( type_ == Type.Cap ) {
            capRates_ = new ArrayList<>(strikes);
            while ( capRates_.size() < floatingLeg_.size() ) {
                capRates_.add(capRates_.get(capRates_.size() - 1));
            }
        } else if ( type_ == Type.Floor ) {
            floorRates_ = new ArrayList<>(strikes);
            while ( floorRates_.size() < floatingLeg_.size() ) {
                floorRates_.add(floorRates_.get(floorRates_.size() - 1));
            }
        } else
            throw new LibraryException("only Cap/Floor types allowed in this constructor");

        final Date evaluationDate = new Settings().evaluationDate();
        for ( final CashFlow cashFlow : floatingLeg_ ) {
            cashFlow.addObserver(this);
        }

        if ( this.termStructure_ != null ) {
            this.termStructure_.addObserver(this);
        }
        evaluationDate.addObserver(this);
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

    public /*@Rate*/double atmRate() {
        return atmRate(termStructure_.currentLink());
    }

    public /*@Rate*/double atmRate(final YieldTermStructure discountCurve) {
        return CashFlows.atmRate(floatingLeg_, discountCurve, false, discountCurve.referenceDate(), null, null);
    }

    @Override
    public void deepUpdate() {
        for ( final CashFlow cf : floatingLeg_ ) {
            if ( cf instanceof final Observer o ) {
                o.deepUpdate();
            }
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
        QL.require(i >= 0 && i < floatingLeg_.size(),
                "optionlet number " + (i + 1) + " does not exist, only " + floatingLeg_.size());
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

    public Date lastFixingDate() {
        final CashFlow lastCoupon = floatingLeg_.get(floatingLeg_.size() - 1); // no linkedlist :-(
        final FloatingRateCoupon lastFloatingCoupon = (FloatingRateCoupon) lastCoupon;
        return lastFloatingCoupon.fixingDate();
    }

    /** Returns the cached engine results, casting to Instrument.ResultsImpl. */
    private Instrument.ResultsImpl engineResults() {
        NPV();
        return (Instrument.ResultsImpl) engine.getResults();
    }

    //
    // additional-result accessors for the per-optionlet vectors populated
    // by BlackCapFloorEngine (and, when wired, BachelierCapFloorEngine).
    //
    // <p>C++ QuantLib v1.42.1 does NOT declare named accessors on
    // {@code CapFloor}; callers read the named entries directly via the
    // templated {@code Instrument::result<T>("optionletsPrice")} on the
    // base class (e.g. test-suite/capfloor.cpp:615-616, 697-714). Java's
    // {@link Instrument#fetchResults} does not copy the engine's
    // {@code additionalResults} map up to the instrument level, so these
    // accessors are the Java-idiomatic way to expose the per-optionlet
    // vectors that the engine populates. Each accessor triggers
    // {@link #NPV()} so the engine has run, then reads the result from
    // {@code engine.getResults()}.
    //
    // <p>{@code optionletsBPS} is included for API symmetry with the
    // higher-level QuantLib conventions; the in-tree engines do not yet
    // populate it, so it returns {@code null} until a future engine adds it.
    //

    /**
     * Returns the named additional-result entry as a {@code double[]} or {@code null} when the engine has not populated
     * the key. Mirrors the C++ {@code cap->result<std::vector<Real>>(key)} idiom.
     */
    private double[] optionletsArray(final String key) {
        final Object o = engineResults().additionalResults().get(key);
        if ( o == null ) {
            return null;
        }
        if ( o instanceof double[] ) {
            return (double[]) o;
        }
        // Defensive: some engines may store the per-optionlet vector as an
        // Array/Number[]; convert. (Current Black/Bachelier engines store
        // raw double[].)
        if (o instanceof org.jquantlib.math.matrixutilities.Array a) {
            final double[] dst = new double[a.size()];
            for ( int i = 0; i < dst.length; ++i ) {
                dst[i] = a.get(i);
            }
            return dst;
        }
        if ( o instanceof Number[] ) {
            final Number[] src = (Number[]) o;
            final double[] dst = new double[src.length];
            for ( int i = 0; i < src.length; ++i ) {
                dst[i] = src[i].doubleValue();
            }
            return dst;
        }
        throw new LibraryException("unexpected type for additionalResults[\"" + key + "\"]: " + o.getClass().getName());
    }

    /**
     * Per-optionlet NPVs (caplet/floorlet prices). Mirrors the C++
     * {@code cap->result<std::vector<Real>>("optionletsPrice")} call site (test-suite/capfloor.cpp:615-616).
     */
    public double[] optionletsPrice() {
        return optionletsArray("optionletsPrice");
    }

    /**
     * Per-optionlet BPS. Not currently populated by the in-tree engines; returns {@code null}. Reserved for API
     * symmetry.
     */
    public double[] optionletsBPS() {
        return optionletsArray("optionletsBPS");
    }

    /**
     * Per-optionlet analytic delta. Mirrors the C++ {@code cap->result<std::vector<Real>>("optionletsDelta")} call site
     * (test-suite/capfloor.cpp:697-698).
     */
    public double[] optionletsDelta() {
        return optionletsArray("optionletsDelta");
    }

    /**
     * Per-optionlet vega. Mirrors C++ {@code "optionletsVega"} additional result populated by
     * {@link BlackCapFloorEngine#calculate()}.
     */
    public double[] optionletsVega() {
        return optionletsArray("optionletsVega");
    }

    /**
     * Per-optionlet ATM forward (the forward rate used for each caplet pricing). Mirrors C++
     * {@code "optionletsAtmForward"}.
     */
    public double[] optionletsAtmForward() {
        return optionletsArray("optionletsAtmForward");
    }

    /**
     * Per-optionlet Black standard deviation. Mirrors C++ {@code "optionletsStdDev"}; only populated when the cap/floor
     * is not a collar (BlackCapFloorEngine.cpp:164-165).
     */
    public double[] optionletsStdDev() {
        return optionletsArray("optionletsStdDev");
    }

    /**
     * Per-optionlet discount factor at the payment date. Mirrors C++ {@code "optionletsDiscountFactor"}.
     */
    public double[] optionletsDiscountFactor() {
        return optionletsArray("optionletsDiscountFactor");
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
        final CapFloor.ArgumentsImpl arguments = (CapFloor.ArgumentsImpl) args;
        QL.require(arguments != null, "wrong argument type");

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
     * to the trial volatility, triggers the engine, and returns {@code engineNPV - targetValue}.
     *
     * <h3>Derivative</h3>
     * <p>C++ reads the analytical {@code vega} from
     * {@code results.additionalResults["vega"]}. The Java {@link BlackCapFloorEngine} populates the same key (Phase
     * 5e.5b-CFC-d-49), so we read it directly to mirror C++ verbatim. The Java {@link BachelierCapFloorEngine} does not
     * yet populate {@code additionalResults}; when the cap is priced under {@link VolatilityType#Normal} we fall back
     * to a central finite difference with a relative bump of {@code 1e-5}. Both branches feed {@link NewtonSafe}.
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

            // Mirrors C++ cap.setupArguments(engine_->getArguments()).
            // CapFloor.setupArguments is protected on Instrument; this is
            // a nested class of CapFloor so the call is permitted.
            cap.setupArguments(engine_.getArguments());
            engine_.getArguments().validate();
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
            // Prefer the analytical vega populated by the engine (mirrors
            // C++ capfloor.cpp:98-107). Fall back to a central finite
            // difference when the engine has not populated the entry yet
            // (e.g. BachelierCapFloorEngine pre-Phase-5g vega wiring).
            final Object vega = results_.additionalResults().get("vega");
            if ( vega instanceof Number ) {
                return ((Number) vega).doubleValue();
            }
            final double bump = Math.max(1.0e-7, 1.0e-5 * Math.abs(x));
            final double fPlus = op(x + bump);
            final double fMinus = op(x - bump);
            // Restore engine state at x so subsequent op(x) is consistent.
            op(x);
            return (fPlus - fMinus) / (2.0 * bump);
        }
    }

    /**
     * Concrete arguments DTO populated by {@link CapFloor#setupArguments} and consumed by {@link Engine#calculate}.
     * Mirrors C++ CapFloor::arguments fields verbatim (capfloor.hpp:138-154); all v1.42.1 fields including
     * {@code indexes} and {@code spreads} are present and populated by setupArguments. Phase 2j WI-2.2 align:
     * {@code indexes} array added (was declared in Javadoc but not present as a field).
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
            QL.require(endDates.length == startDates.length, "number of start dates different from that of end dates");
            QL.require(accrualTimes.length == startDates.length,
                    "number of start dates different from that of accrual times");
            QL.require(type == CapFloor.Type.Floor || capRates.length == startDates.length,
                    "number of start dates different from that of cap rates");
            QL.require(type == CapFloor.Type.Cap || floorRates.length == startDates.length,
                    "number of start dates different from that of floor rates");
            QL.require(gearings.length == startDates.length, "number of start dates different from that of gearings");
            QL.require(spreads.length == startDates.length, "number of start dates different from that of spreads");
            QL.require(nominals.length == startDates.length, "number of start dates different from that of nominals");
            QL.require(forwards.length == startDates.length, "number of start dates different from that of forwards");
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
