/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.experimental.callablebonds.CallableFixedRateBond;
import org.jquantlib.experimental.callablebonds.CallableZeroCouponBond;
import org.jquantlib.experimental.callablebonds.TreeCallableFixedRateBondEngine;
import org.jquantlib.experimental.callablebonds.TreeCallableZeroCouponBondEngine;
import org.jquantlib.experimental.finitedifferences.FdOrnsteinUhlenbeckVanillaEngine;
import org.jquantlib.experimental.forward.AnalyticHestonForwardEuropeanEngine;
import org.jquantlib.experimental.processes.VegaStressedBlackScholesProcess;
import org.jquantlib.experimental.volatility.SviInterpolatedSmileSection;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.processes.OrnsteinUhlenbeckProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/** Objects built with the default arguments of the constructors give the values of C++. */
public class DefaultArgumentsTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final DayCounter DC = new Actual365Fixed();
    private static final Calendar CALENDAR = new Target();

    private final ReferenceReader ref = ReferenceReader.load("experimental/experimental_default_arguments");
    private final ReferenceCheck check = new ReferenceCheck();
    private FlatForward curve;
    private Handle<YieldTermStructure> rates;
    private Handle<Quote> spot;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
        curve = new FlatForward(TODAY.clone(), 0.03, DC);
        rates = new Handle<YieldTermStructure>(curve);
        spot = new Handle<Quote>(new SimpleQuote(100.0));
    }

    private static Date in(final int n, final TimeUnit unit) {
        return TODAY.add(new Period(n, unit));
    }

    private static VanillaOption option() {
        return new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 100.0),
                new EuropeanExercise(in(1, TimeUnit.Years)));
    }

    @Test
    public void testCallableBonds() {
        final Schedule schedule = new MakeSchedule().from(TODAY.clone()).to(in(5, TimeUnit.Years))
                .withCalendar(CALENDAR).withFrequency(Frequency.Semiannual).backwards().schedule();
        final HullWhite model = new HullWhite(rates);
        final DayCounter thirty360 = new Thirty360(Thirty360.Convention.BondBasis);

        final CallableFixedRateBond fixed =
                new CallableFixedRateBond(3, 100.0, schedule, new double[] { 0.05 }, thirty360);
        fixed.setPricingEngine(new TreeCallableFixedRateBondEngine(model, 40));
        check.value("fixed", ref.getCase("callable fixed-rate bond").expectedRaw(), fixed::cleanPrice);

        final CallableZeroCouponBond zero =
                new CallableZeroCouponBond(3, 100.0, CALENDAR, in(5, TimeUnit.Years), thirty360);
        zero.setPricingEngine(new TreeCallableZeroCouponBondEngine(model, 40));
        check.value("zero", ref.getCase("callable zero-coupon bond").expectedRaw(), zero::cleanPrice);
        check.assertNoDifference();
    }

    @Test
    public void testOrnsteinUhlenbeckEngine() {
        final VanillaOption option = option();
        final OrnsteinUhlenbeckProcess process = new OrnsteinUhlenbeckProcess(1.0, 20.0, 100.0, 105.0);
        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(4.0, in(6, TimeUnit.Months)));

        option.setPricingEngine(new FdOrnsteinUhlenbeckVanillaEngine(process, curve));
        check.value("option", ref.getCase("Ornstein-Uhlenbeck option").expectedRaw(), option::NPV);
        option.setPricingEngine(new FdOrnsteinUhlenbeckVanillaEngine(process, curve, dividends));
        check.value("dividend", ref.getCase("Ornstein-Uhlenbeck option, dividend").expectedRaw(), option::NPV);
        option.setPricingEngine(new FdOrnsteinUhlenbeckVanillaEngine(process, curve, dividends, 50, 60));
        check.value("grid", ref.getCase("Ornstein-Uhlenbeck option, dividend, grid").expectedRaw(), option::NPV);
        check.assertNoDifference();
    }

    @Test
    public void testForwardHestonEngine() {
        final HestonProcess process = new HestonProcess(rates, rates, spot, 0.09, 1.2, 0.08, 0.5, -0.5);
        final AnalyticHestonEngine engine =
                new AnalyticHestonForwardEuropeanEngine(process).forwardChF(spot, 0.07);
        final VanillaOption option = option();
        option.setPricingEngine(engine);
        final org.json.JSONObject cpp =
                (org.json.JSONObject) ref.getCase("engine of the forward Heston engine").expectedRaw();
        check.value("NPV", cpp.get("NPV"), option::NPV);
        check.same("evaluations", cpp.get("evaluations"), engine::numberOfEvaluations);
        check.assertNoDifference();
    }

    @Test
    public void testVegaStressedProcess() {
        final Handle<BlackVolTermStructure> vol =
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY.clone(), CALENDAR, 0.2, DC));
        final List<VegaStressedBlackScholesProcess> processes = List.of(
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol),
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol, 0.5),
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol, 0.5, 1.0),
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol, 0.5, 1.0, 90.0),
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol, 0.5, 1.0, 90.0, 110.0),
                new VegaStressedBlackScholesProcess(spot, rates, rates, vol, 0.5, 1.0, 90.0, 110.0, 0.1));
        final org.json.JSONArray cpp = (org.json.JSONArray) ref.getCase("vega stressed process").expectedRaw();
        for (int i = 0; i < processes.size(); i++) {
            final VegaStressedBlackScholesProcess p = processes.get(i);
            check.values("process " + i, cpp.get(i), () -> new double[] { p.getLowerTimeBorderForStressTest(),
                    p.getUpperTimeBorderForStressTest(), p.getLowerAssetBorderForStressTest(),
                    p.getUpperAssetBorderForStressTest(), p.getStressLevel(), p.diffusion(0.75, 100.0),
                    p.diffusion(0.25, 100.0) });
        }
        check.assertNoDifference();
    }

    @Test
    public void testSviSection() {
        final double[] strikes = { 80.0, 90.0, 100.0, 110.0, 120.0 };
        final double[] vols = { 0.30, 0.26, 0.235, 0.225, 0.22 };
        final SviInterpolatedSmileSection section = new SviInterpolatedSmileSection(in(1, TimeUnit.Years), 100.0,
                strikes, false, 0.235, vols, 0.02, 0.1, 0.2, -0.3, 0.0, false, false, false, false, false);
        try {
            final List<Double> volatilities = new ArrayList<>();
            for (double k = 75.0; k <= 125.0; k += 10.0) {
                volatilities.add(section.volatility(k));
            }
            check.values("volatilities", ref.getCase("SVI section").expectedRaw(),
                    () -> volatilities.stream().mapToDouble(Double::doubleValue).toArray());
            check.assertNoDifference();
        } finally {
            new Settings().evaluationDate().deleteObserver(section);
        }
    }
}
