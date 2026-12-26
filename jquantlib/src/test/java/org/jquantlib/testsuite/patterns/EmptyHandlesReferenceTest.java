/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.patterns;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.cashflow.LinearTsrPricer;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.experimental.coupons.LognormalCmsSpreadPricer;
import org.jquantlib.experimental.models.HestonSLVFDMModel;
import org.jquantlib.experimental.models.HestonSLVFokkerPlanckFdmParams;
import org.jquantlib.experimental.models.HestonSLVMCModel;
import org.jquantlib.indexes.EquityIndex;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.methods.finitedifferences.operators.FdmSquareRootFwdOp.TransformationType;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.capfloor.gaussian1d.Gaussian1dCapFloorEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dFloatFloatSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dNonstandardSwaptionEngine;
import org.jquantlib.pricingengines.swaption.gaussian1d.Gaussian1dSwaptionEngine;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.LocalVolTermStructure;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.volatilities.LocalConstantVol;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.OvernightIndexFutureRateHelper;
import org.jquantlib.testsuite.util.Flag;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observable;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Objects that are given an empty handle: whether they notify their observers when the handle is linked, and when what
 * it is linked to changes. Some classes register with a handle only when it is not empty in the constructor. Reference:
 * {@code migration-harness/cpp/probes/patterns/empty_handles_probe.cpp}.
 */
public class EmptyHandlesReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("patterns/empty_handles");
    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Calendar CALENDAR = new Target();
    private static final DayCounter DC = new Actual365Fixed();

    private final ReferenceCheck check = new ReferenceCheck();
    private SimpleQuote rate;
    private SimpleQuote quote;
    private SimpleQuote volatility;
    private YieldTermStructure curve;
    private LocalVolTermStructure localVol;
    private Handle<YieldTermStructure> flat;
    private Handle<Quote> spot;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        rate = new SimpleQuote(0.03);
        quote = new SimpleQuote(0.5);
        volatility = new SimpleQuote(0.2);
        curve = new FlatForward(TODAY, new Handle<Quote>(rate), DC);
        localVol = new LocalConstantVol(TODAY, new Handle<Quote>(volatility), DC);
        flat = new Handle<>(new FlatForward(TODAY, 0.02, DC));
        spot = new Handle<>(new SimpleQuote(100.0));
    }

    @Test
    public void equityIndex() {
        final RelinkableHandle<YieldTermStructure> interest = new RelinkableHandle<>();
        final RelinkableHandle<YieldTermStructure> dividend = new RelinkableHandle<>();
        final RelinkableHandle<Quote> price = new RelinkableHandle<>();
        final EquityIndex index = new EquityIndex("equity", CALENDAR, new EURCurrency(), interest, dividend, price);
        compare("equity index, interest", interest, curve, rate, index);
        compare("equity index, dividend", dividend, curve, rate, index);
        compare("equity index, spot", price, quote, quote, index);
        check.assertNoDifference();
    }

    @Test
    public void couponPricers() {
        final Handle<SwaptionVolatilityStructure> surface = new Handle<>(
                new ConstantSwaptionVolatility(TODAY, CALENDAR, BusinessDayConvention.Following, 0.2, DC));
        final Handle<Quote> reversion = new Handle<>(new SimpleQuote(0.01));
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>();
        compare("linear TSR pricer, discount curve", discount, curve, rate,
                new LinearTsrPricer(surface, reversion, discount));
        final RelinkableHandle<Quote> correlation = new RelinkableHandle<>();
        final RelinkableHandle<Quote> second = new RelinkableHandle<>();
        final RelinkableHandle<YieldTermStructure> spreadDiscount = new RelinkableHandle<>();
        final LognormalCmsSpreadPricer spread = new LognormalCmsSpreadPricer(new LinearTsrPricer(surface, reversion),
                correlation, spreadDiscount);
        compare("spread pricer, correlation", correlation, quote, quote, spread);
        compare("spread pricer, discount curve", spreadDiscount, curve, rate, spread);
        spread.setCorrelation(second);
        compare("spread pricer, first correlation after the second was set", correlation, quote, quote, spread);
        compare("spread pricer, second correlation", second, quote, quote, spread);
        spread.setCorrelation();
        compare("spread pricer, second correlation after it was taken away", second, quote, quote, spread);
        check.assertNoDifference();
    }

    @Test
    public void engines() {
        final GeneralizedBlackScholesProcess process = new GeneralizedBlackScholesProcess(spot, flat, flat,
                new Handle<BlackVolTermStructure>(new BlackConstantVol(TODAY, CALENDAR, 0.2, DC)));
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>();
        compare("analytic European engine, discount curve", discount, curve, rate,
                new AnalyticEuropeanEngine(process, discount));

        final Handle<Gaussian1dModel> model = new Handle<>(new Gsr(flat, List.of(), new double[] {0.01}, 0.03, 15.0));
        final RelinkableHandle<Quote> oas = new RelinkableHandle<>();
        compare("Gaussian1d swaption engine, discount curve", discount, curve, rate,
                new Gaussian1dSwaptionEngine(model, 64, 7.0, true, false, discount));
        final Gaussian1dNonstandardSwaptionEngine nonstandard =
                new Gaussian1dNonstandardSwaptionEngine(model, 64, 7.0, true, false, oas, discount);
        compare("Gaussian1d nonstandard swaption engine, discount curve", discount, curve, rate, nonstandard);
        compare("Gaussian1d nonstandard swaption engine, spread", oas, quote, quote, nonstandard);
        final Gaussian1dFloatFloatSwaptionEngine floatFloat =
                new Gaussian1dFloatFloatSwaptionEngine(model, 64, 7.0, true, false, oas, discount);
        compare("Gaussian1d float float swaption engine, discount curve", discount, curve, rate, floatFloat);
        compare("Gaussian1d float float swaption engine, spread", oas, quote, quote, floatFloat);
        compare("Gaussian1d cap engine, discount curve", discount, curve, rate,
                new Gaussian1dCapFloorEngine(model.currentLink(), 64, 7.0, true, false, discount));
        // the curve is there from the beginning
        discount.linkTo(curve);
        compare("Gaussian1d swaption engine, first discount curve", discount, flat.currentLink(), rate,
                new Gaussian1dSwaptionEngine(model, 64, 7.0, true, false, discount));
        discount.linkTo(curve);
        compare("Gaussian1d cap engine, first discount curve", discount, flat.currentLink(), rate,
                new Gaussian1dCapFloorEngine(model.currentLink(), 64, 7.0, true, false, discount));
        check.assertNoDifference();
    }

    @Test
    public void hestonStochasticLocalVolatility() {
        final HestonModel heston = new HestonModel(new HestonProcess(flat, flat, spot, 0.04, 1.0, 0.04, 0.3, -0.5));
        final HestonSLVFokkerPlanckFdmParams params = new HestonSLVFokkerPlanckFdmParams(101, 101, 50, 20, 2.0, 0, 2,
                0.1, 1e-4, 10000, 1e-5, 1e-5, 0.0000025, 1.0, 0.1, 0.9, 1e-5,
                HestonSLVFokkerPlanckFdmParams.GreensFctAlgorithm.ZeroCorrelation, TransformationType.Log,
                FdmSchemeDesc.ModifiedCraigSneyd());
        final RelinkableHandle<LocalVolTermStructure> local = new RelinkableHandle<>();
        final RelinkableHandle<HestonModel> model = new RelinkableHandle<>();
        final HestonSLVFDMModel fdm = new HestonSLVFDMModel(local, model, TODAY.add(365), params);
        fdm.alwaysForwardNotifications();
        refused("Heston SLV by finite differences, empty model", fdm::hestonProcess);
        refused("Heston SLV by finite differences, empty volatility", fdm::localVol);
        compare("Heston SLV by finite differences, volatility", local, localVol, volatility, fdm);
        compare("Heston SLV by finite differences, model", model, heston, () -> heston.setParams(heston.params()),
                fdm);

        final MTBrownianGeneratorFactory generators = new MTBrownianGeneratorFactory(42);
        refused("Heston SLV by Monte Carlo, constructor without model",
                () -> new HestonSLVMCModel(local, model, generators, TODAY.add(365)));
        final HestonSLVMCModel mc = new HestonSLVMCModel(local, new Handle<>(heston), generators, TODAY.add(365));
        mc.alwaysForwardNotifications();
        refused("Heston SLV by Monte Carlo, empty volatility", mc::localVol);
        compare("Heston SLV by Monte Carlo, volatility", local, localVol, volatility, mc);
        check.assertNoDifference();
    }

    @Test
    public void overnightFutureHelper() {
        final RelinkableHandle<Quote> convexity = new RelinkableHandle<>();
        compare("overnight future helper, convexity adjustment", convexity, quote, quote,
                new OvernightIndexFutureRateHelper(new Handle<Quote>(new SimpleQuote(99.0)),
                        new Date(16, Month.December, 2015), new Date(16, Month.March, 2016), new Estr(), convexity));
        check.assertNoDifference();
    }

    private <T extends Observable> void compare(final String name, final RelinkableHandle<T> handle, final T target,
            final SimpleQuote source, final Observable observable) {
        compare(name, handle, target, () -> source.setValue(source.value() + 0.001), observable);
    }

    /** The link of the empty handle, a change of what it is linked to, and the end of the link. */
    private <T extends Observable> void compare(final String name, final RelinkableHandle<T> handle, final T target,
            final Runnable change, final Observable observable) {
        final JSONObject expected = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        final Flag flag = new Flag();
        observable.addObserver(flag);
        step(name, "linked", expected, flag, () -> handle.linkTo(target));
        step(name, "changed", expected, flag, change);
        step(name, "reset", expected, flag, handle::reset);
    }

    private void step(final String name, final String what, final JSONObject expected, final Flag flag,
            final Runnable action) {
        flag.lower();
        action.run();
        check.same(name + ", " + what, expected.get(what), flag::isUp);
    }

    private void refused(final String name, final Runnable action) {
        check.error(name, REFERENCE.getCase(name).expectedRaw(), action);
    }
}
