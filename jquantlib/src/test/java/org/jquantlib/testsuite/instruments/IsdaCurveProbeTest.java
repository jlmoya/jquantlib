/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.CppComparison.numbers;
import static org.junit.Assert.assertEquals;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.MakeCreditDefaultSwap;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

public class IsdaCurveProbeTest {

    private final SavedSettings saved = new SavedSettings();

    @After
    public void restore() {
        saved.close();
    }

    @Test
    public void curveAndUpfrontSweep() {
        final ReferenceReader.Case probe = ReferenceReader.load("instruments/cds_isda_engine")
                .getCase("testIsdaEngine_usdCurveAndSweep");
        final JSONObject in = probe.inputs();
        final JSONObject cpp = (JSONObject) probe.expectedRaw();
        new Settings().setEvaluationDate(new Date(in.getLong("tradeDate")));
        final WeekendsOnly calendar = new WeekendsOnly();
        final BusinessDayConvention roll = BusinessDayConvention.ModifiedFollowing;
        final double[] deposits = numbers(in.getJSONArray("depQuotes"));
        final double[] swaps = numbers(in.getJSONArray("swapQuotes"));
        final RateHelper[] helpers = new RateHelper[deposits.length + swaps.length];
        for (int i = 0; i < deposits.length; ++i) {
            helpers[i] = new DepositRateHelper(deposits[i],
                    new Period(in.getJSONArray("depTenors").getInt(i), TimeUnit.Months),
                    2, calendar, roll, false, new Actual360());
        }
        final IborIndex ibor = new IborIndex("IsdaIbor", new Period(3, TimeUnit.Months), 2,
                new America.USDCurrency(), calendar, roll, false, new Actual360());
        for (int i = 0; i < swaps.length; ++i) {
            helpers[deposits.length + i] = new SwapRateHelper(swaps[i],
                    new Period(in.getJSONArray("swapTenors").getInt(i), TimeUnit.Years), calendar,
                    Frequency.Semiannual, roll, new Thirty360(Thirty360.Convention.BondBasis), ibor);
        }
        final PiecewiseYieldCurve<Discount, LogLinear, IterativeBootstrap> curve = new PiecewiseYieldCurve<>(
                Discount.class, LogLinear.class, IterativeBootstrap.class, 0, calendar, helpers, new Actual365Fixed());
        final ReferenceCheck check = new ReferenceCheck();
        final JSONArray dates = cpp.getJSONArray("helperDates");
        assertEquals(dates.length(), helpers.length);
        for (int i = 0; i < helpers.length; ++i) {
            final JSONObject row = dates.getJSONObject(i);
            final RateHelper helper = helpers[i];
            check.date("earliest " + i, row.get("earliestDate"), helper::earliestDate);
            check.date("latest " + i, row.get("latestDate"), helper::latestDate);
            check.date("relevant " + i, row.get("latestRelevantDate"), helper::latestRelevantDate);
            check.date("maturity " + i, row.get("maturityDate"), helper::maturityDate);
            check.date("pillar " + i, row.get("pillarDate"), helper::pillarDate);
        }
        for (final Object item : cpp.getJSONArray("sampleDiscounts")) {
            final JSONObject row = (JSONObject) item;
            final Date date = new Date(row.getLong("date"));
            check.value("discount " + date, row.get("discount"), () -> curve.discount(date));
        }
        final JSONArray nodes = cpp.getJSONArray("curveNodes");
        assertEquals(nodes.length(), curve.dates().length);
        for (int i = 0; i < nodes.length(); ++i) {
            final JSONObject node = nodes.getJSONObject(i);
            final int j = node.getInt("index");
            check.date("node " + i, node.get("date"), () -> curve.dates()[j]);
            check.value("time " + i, node.get("time"), () -> curve.times()[j]);
            check.value("node discount " + i, node.get("discount"), () -> curve.data()[j]);
        }
        final RelinkableHandle<YieldTermStructure> discount = new RelinkableHandle<>(curve);
        for (final Object item : cpp.getJSONArray("upfrontSweep")) {
            final JSONObject row = (JSONObject) item;
            final Date end = new Date(row.getLong("termDate"));
            final double recovery = row.getDouble("recovery");
            final CreditDefaultSwap quote = new MakeCreditDefaultSwap(end, row.getDouble("spread"))
                    .withNominal(1.0e7).build();
            final double hazard = quote.impliedHazardRate(0.0, discount, new Actual365Fixed(), recovery,
                    1.0e-10, CreditDefaultSwap.PricingModel.ISDA);
            final RelinkableHandle<DefaultProbabilityTermStructure> probability = new RelinkableHandle<>(
                    new FlatHazardRate(0, calendar, hazard, new Actual365Fixed()));
            final IsdaCdsEngine engine = new IsdaCdsEngine(probability, recovery, discount, null,
                    IsdaCdsEngine.NumericalFix.Taylor, IsdaCdsEngine.AccrualBias.HalfDayBias,
                    IsdaCdsEngine.ForwardsInCouponPeriod.Piecewise);
            final CreditDefaultSwap trade = new MakeCreditDefaultSwap(end, 0.01).withNominal(1.0e7)
                    .withPricingEngine(engine).build();
            final int i = row.getInt("index");
            check.value("hazard " + i, row.get("hazardRate"), () -> hazard);
            check.value("upfront " + i, row.get("fairUpfront"), trade::fairUpfront);
            check.value("payment " + i, row.get("notionalUpfront"), () -> trade.notional() * trade.fairUpfront());
        }
        check.assertNoDifference();
    }
}
