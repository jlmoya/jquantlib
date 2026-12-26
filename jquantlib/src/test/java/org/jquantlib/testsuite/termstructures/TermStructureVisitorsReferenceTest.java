/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Event;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.America;
import org.jquantlib.currencies.Money;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.commodities.CommodityCashFlow;
import org.jquantlib.experimental.credit.AtomicDefault;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.DefaultType;
import org.jquantlib.experimental.credit.Restructuring;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.mcbasket.PathPayoff;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.ConstNotionalCrossCurrencySwapRateHelper;
import org.jquantlib.experimental.termstructures.IborIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIborBasisSwapRateHelper;
import org.jquantlib.experimental.termstructures.OvernightIndexedFundingRateHelper;
import org.jquantlib.experimental.termstructures.OvernightOvernightBasisSwapRateHelper;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceCurve;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceSurface;
import org.jquantlib.experimental.volatility.SABRVolTermStructure;
import org.jquantlib.indexes.BMAIndex;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.Euribor3M;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.bonds.FixedRateBond;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVarianceTermStructure;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.BlackVolatilityTermStructure;
import org.jquantlib.termstructures.BootstrapHelper;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.inflation.ZeroCouponInflationSwapHelper;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.BlackVarianceSurface;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.ImpliedVolTermStructure;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.LocalVolCurve;
import org.jquantlib.termstructures.volatilities.LocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.BlackVolatilitySurfaceDelta;
import org.jquantlib.termstructures.volatilities.equityfx.FixedLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.HestonBlackVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.NoExceptLocalVolSurface;
import org.jquantlib.termstructures.volatilities.equityfx.PiecewiseBlackVarianceSurface;
import org.jquantlib.termstructures.yieldcurves.BMASwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.CPIBondHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.FraRateHelper;
import org.jquantlib.termstructures.yieldcurves.FuturesRateHelper;
import org.jquantlib.termstructures.yieldcurves.FxSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.MultipleResetsSwapRateHelper;
import org.jquantlib.termstructures.yieldcurves.OISRateHelper;
import org.jquantlib.termstructures.yieldcurves.OvernightIndexFutureRateHelper;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.UnitedStates;
import org.jquantlib.util.PolymorphicVisitable;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The visitors that bootstrap helpers, volatility term structures, path payoffs, commodity cash flows and default
 * events accept, against C++. Reference:
 * {@code migration-harness/cpp/probes/termstructures/term_structure_visitors_probe.cpp}.
 */
public class TermStructureVisitorsReferenceTest {

    private static final List<Class<?>> RATE_HELPERS = List.of(RateHelper.class, DepositRateHelper.class,
            FraRateHelper.class, FuturesRateHelper.class, SwapRateHelper.class, OISRateHelper.class,
            MultipleResetsSwapRateHelper.class, OvernightIndexFutureRateHelper.class, BMASwapRateHelper.class,
            FxSwapRateHelper.class, BondHelper.class, FixedRateBondHelper.class, CPIBondHelper.class,
            IborIborBasisSwapRateHelper.class, OvernightIborBasisSwapRateHelper.class,
            ConstNotionalCrossCurrencySwapRateHelper.class, ConstNotionalCrossCurrencyBasisSwapRateHelper.class,
            MtMCrossCurrencyBasisSwapRateHelper.class, OvernightOvernightBasisSwapRateHelper.class,
            OvernightIndexedFundingRateHelper.class);

    private static final List<Class<?>> BLACK_VOLS = List.of(BlackVolTermStructure.class,
            BlackVolatilityTermStructure.class, BlackVarianceTermStructure.class, BlackConstantVol.class,
            ImpliedVolTermStructure.class, BlackVarianceCurve.class, BlackVarianceSurface.class,
            PiecewiseBlackVarianceSurface.class, BlackVolatilitySurfaceDelta.class, ExtendedBlackVarianceCurve.class,
            ExtendedBlackVarianceSurface.class);

    private static final List<Class<?>> LOCAL_VOLS = List.of(LocalVolTermStructure.class, LocalConstantVol.class,
            LocalVolCurve.class, LocalVolSurface.class);

    private static final List<Class<?>> EVENTS = List.of(Event.class, CashFlow.class, CommodityCashFlow.class,
            DefaultEvent.class, DefaultEvent.DefaultSettlement.class);

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date START = new Date(18, Month.September, 2015);
    private static final Date DECEMBER = new Date(16, Month.December, 2015);
    private static final Date MARCH = new Date(16, Month.March, 2016);
    private static final Date END = new Date(18, Month.September, 2020);
    private static final BusinessDayConvention FOLLOWING = BusinessDayConvention.Following;
    private static final BusinessDayConvention UNADJUSTED = BusinessDayConvention.Unadjusted;
    private static final Period THREE_MONTHS = new Period(3, TimeUnit.Months);
    private static final Period FIVE_YEARS = new Period(5, TimeUnit.Years);

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceReader reference = ReferenceReader.load("termstructures/term_structure_visitors");
    private final ReferenceCheck check = new ReferenceCheck();

    private final Calendar target = new Target();
    private final DayCounter dc = new Actual365Fixed();
    private final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);
    private final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, dc));
    private final Handle<Quote> quote = new Handle<Quote>(new SimpleQuote(0.02));
    private final ZeroInflationIndex rpi = new UKRPI();

    @Before
    public void setUp() {
        settings.setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
    }

    /** Knows some classes, and records under which of them it was called. */
    private static final class RecordingVisitor implements PolymorphicVisitor {
        private final List<Class<?>> known;
        private final JSONArray visited = new JSONArray();

        RecordingVisitor(final List<Class<?>> known) {
            this.known = known;
        }

        @Override
        public <T> Visitor<T> visitor(final Class<? extends T> klass) {
            return known.contains(klass) ? element -> visited.put(klass.getSimpleName()) : null;
        }
    }

    private static JSONArray accepted(final PolymorphicVisitable visitable, final List<Class<?>> classes) {
        final JSONArray accepted = new JSONArray();
        for (final Class<?> c : classes) {
            final RecordingVisitor visitor = new RecordingVisitor(List.of(c));
            try {
                visitable.accept(visitor);
            } catch (final LibraryException e) {
                // the visitor is refused
            }
            visitor.visited.forEach(accepted::put);
        }
        return accepted;
    }

    private void compare(final PolymorphicVisitable visitable, final List<Class<?>> classes) {
        compare(visitable.getClass().getSimpleName(), visitable, classes);
    }

    private void compare(final String name, final PolymorphicVisitable visitable, final List<Class<?>> classes) {
        compare(name, (JSONObject) reference.getCase(name).expectedRaw(), visitable, classes);
    }

    private void compare(final String name, final JSONObject cpp, final PolymorphicVisitable visitable,
            final List<Class<?>> classes) {
        final Set<String> names = classes.stream().map(Class::getSimpleName).collect(Collectors.toSet());
        final JSONArray expected = new JSONArray();
        cpp.getJSONArray("accepted").forEach(c -> {
            if (names.contains(c)) {
                expected.put(c);
            }
        });
        check.same(name + " accepts", expected.toString(), () -> accepted(visitable, classes).toString());
        check.same(name + " chooses", cpp.get("chosen").toString(), () -> {
            final RecordingVisitor visitor = new RecordingVisitor(classes);
            visitable.accept(visitor);
            return visitor.visited.toString();
        });
        check.error(name + ", other visitor", cpp.get("none"),
                () -> visitable.accept(new RecordingVisitor(List.of())));
    }

    @Test
    public void rateHelpersMatchCpp() {
        final Handle<Quote> second = new Handle<Quote>(new SimpleQuote(0.001));
        final Handle<Quote> price = new Handle<Quote>(new SimpleQuote(101.0));
        final IborIndex euribor6 = new Euribor6M(curve);
        final IborIndex euribor3 = new Euribor3M(curve);
        final IborIndex libor = new USDLibor(THREE_MONTHS, curve);
        final Estr estr = new Estr(curve);
        final Schedule schedule = new Schedule(START, END, new Period(6, TimeUnit.Months), target, UNADJUSTED,
                UNADJUSTED, DateGeneration.Rule.Backward, false);
        final double[] coupons = {0.04};
        final List<RateHelper> helpers = List.of(new DepositRateHelper(quote, euribor6),
                new FraRateHelper(quote, THREE_MONTHS, euribor6),
                new FuturesRateHelper(quote, DECEMBER, euribor3, second),
                new SwapRateHelper(quote, FIVE_YEARS, target, Frequency.Annual, UNADJUSTED, thirty360, euribor6),
                new OISRateHelper(2, FIVE_YEARS, quote, estr),
                new MultipleResetsSwapRateHelper(2, FIVE_YEARS, quote, euribor3, 2, new Handle<YieldTermStructure>(),
                        RateAveraging.Type.Compound, 0.0, Frequency.NoFrequency, null,
                        BusinessDayConvention.ModifiedFollowing),
                new OvernightIndexFutureRateHelper(quote, DECEMBER, MARCH, estr, second),
                new BMASwapRateHelper(quote, FIVE_YEARS, 1, new UnitedStates(UnitedStates.Market.SETTLEMENT),
                        THREE_MONTHS, FOLLOWING, dc, new BMAIndex(curve), libor),
                new FxSwapRateHelper(quote, second, new Period(1, TimeUnit.Years), 2, target, FOLLOWING, false, true,
                        curve));
        final List<RateHelper> others = List.of(
                new BondHelper(price, new FixedRateBond(3, 100.0, schedule, coupons, thirty360)),
                new FixedRateBondHelper(price, 3, 100.0, schedule, coupons, thirty360),
                new CPIBondHelper(price, 3, 100.0, 250.0, THREE_MONTHS, rpi, CPI.InterpolationType.Flat, schedule,
                        coupons, thirty360, FOLLOWING, new Date(), new Calendar(), new Period(), new Calendar(),
                        UNADJUSTED, false),
                new IborIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false, euribor3, euribor6,
                        curve, true),
                new OvernightIborBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false, estr, euribor3,
                        curve),
                new OvernightOvernightBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false,
                        new Eonia(curve), estr, curve, false),
                new OvernightIndexedFundingRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false, estr,
                        THREE_MONTHS, dc),
                new ConstNotionalCrossCurrencySwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false,
                        Frequency.Annual, thirty360, libor, curve, true),
                new ConstNotionalCrossCurrencyBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false,
                        euribor3, libor, curve, true, true),
                new MtMCrossCurrencyBasisSwapRateHelper(quote, FIVE_YEARS, 2, target, FOLLOWING, false, euribor3,
                        libor, curve, true, true, true));
        for (final RateHelper helper : Stream.concat(helpers.stream(), others.stream()).toList()) {
            compare(helper, RATE_HELPERS);
            bootstrapHelper(helper);
        }
        check.assertNoDifference();
    }

    /** In C++ RateHelper and DefaultProbabilityHelper are names for a BootstrapHelper, and not classes of their own. */
    private void bootstrapHelper(final BootstrapHelper<?> helper) {
        check.same(helper.getClass().getSimpleName() + " accepts", "[\"BootstrapHelper\"]",
                () -> accepted(helper, List.of(BootstrapHelper.class)).toString());
    }

    @Test
    public void otherHelpersMatchCpp() {
        final SpreadCdsHelper cds = new SpreadCdsHelper(0.01, FIVE_YEARS, 1, target, Frequency.Quarterly, FOLLOWING,
                DateGeneration.Rule.CDS, dc, 0.4, curve);
        compare(cds, List.of(DefaultProbabilityHelper.class));
        bootstrapHelper(cds);
        compare(new ZeroCouponInflationSwapHelper(quote, THREE_MONTHS, END, target, FOLLOWING, dc, rpi,
                CPI.InterpolationType.Flat), List.of(BootstrapHelper.class));
        check.assertNoDifference();
    }

    @Test
    public void volatilitiesMatchCpp() {
        final Date[] dates = {MARCH, END};
        final double[] strikes = {90.0, 110.0};
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<Quote> vol = new Handle<Quote>(new SimpleQuote(0.2));
        final Matrix vols = new Matrix(2, 2).fill(0.2);
        final BlackConstantVol constantVol = new BlackConstantVol(TODAY, target, 0.2, dc);
        final Handle<BlackVolTermStructure> blackVol = new Handle<BlackVolTermStructure>(constantVol);
        final BlackVarianceCurve varianceCurve = new BlackVarianceCurve(TODAY, dates, new double[] {0.2, 0.2}, dc);
        final HestonModel heston = new HestonModel(
                new HestonProcess(curve, curve, spot, 0.04, 1.0, 0.04, 0.5, -0.5));
        for (final BlackVolTermStructure v : List.of(constantVol, new ImpliedVolTermStructure(blackVol, MARCH),
                varianceCurve, new BlackVarianceSurface(TODAY, target, dates, new Array(strikes), vols, dc),
                new PiecewiseBlackVarianceSurface(TODAY, END, new FlatSmileSection(END, 0.2, dc, TODAY), dc),
                new BlackVolatilitySurfaceDelta(TODAY, dates, new double[] {-0.25}, new double[] {0.25}, true,
                        new Matrix(2, 3).fill(0.2), dc, target, spot, curve, curve),
                new ExtendedBlackVarianceCurve(TODAY, dates, List.of(vol, vol), dc),
                new SABRVolTermStructure(0.2, 1.0, 0.3, -0.2, 100.0, 0.03, TODAY, dc),
                new HestonBlackVolSurface(new Handle<HestonModel>(heston)))) {
            compare(v, BLACK_VOLS);
        }
        // C++ cannot make this surface, because its constructor reads behind the end of the volatilities. Its accept
        // (extendedblackvariancesurface.hpp) is the one of the curve with another name.
        final String curveName = "ExtendedBlackVarianceCurve";
        final String surfaceName = "ExtendedBlackVarianceSurface";
        compare(surfaceName, new JSONObject(reference.getCase(curveName).expectedRaw().toString()
                .replace(curveName, surfaceName)),
                new ExtendedBlackVarianceSurface(TODAY, target, dates, strikes, List.of(vol, vol, vol, vol), dc),
                BLACK_VOLS);

        for (final LocalVolTermStructure v : List.of(new LocalConstantVol(TODAY, 0.2, dc),
                new LocalVolCurve(new Handle<BlackVarianceCurve>(varianceCurve)),
                new LocalVolSurface(blackVol, curve, curve, 100.0),
                new NoExceptLocalVolSurface(blackVol, curve, curve, 100.0, 0.1),
                new FixedLocalVolSurface(TODAY, List.of(dates), strikes, vols, dc,
                        FixedLocalVolSurface.Extrapolation.ConstantExtrapolation,
                        FixedLocalVolSurface.Extrapolation.ConstantExtrapolation))) {
            compare(v, LOCAL_VOLS);
        }
        check.assertNoDifference();
    }

    @Test
    public void pathPayoffsMatchCpp() {
        compare("PathPayoff", new PathPayoff() {
            @Override
            public String name() {
                return "basket";
            }

            @Override
            public String description() {
                return "basket";
            }

            @Override
            public void value(final Matrix path, final List<Handle<YieldTermStructure>> forwardTermStructures,
                    final Array payments, final Array exercises, final List<Array> states) {
                // only visited
            }

            @Override
            public int basisSystemDimension() {
                return 0;
            }
        }, List.of(PathPayoff.class));
        check.assertNoDifference();
    }

    @Test
    public void eventsMatchCpp() {
        final Money money = new Money(100.0, new America.USDCurrency());
        compare(new CommodityCashFlow(MARCH, money, money, money, money, 1.0, 1.0, true), EVENTS);
        final DefaultEvent event = new DefaultEvent(MARCH,
                new DefaultType(AtomicDefault.Type.Bankruptcy, Restructuring.XR), new America.USDCurrency(),
                Seniority.SnrFor, END, 0.4);
        compare(event, EVENTS);
        compare(event.settlement(), EVENTS);
        check.assertNoDifference();
    }
}
