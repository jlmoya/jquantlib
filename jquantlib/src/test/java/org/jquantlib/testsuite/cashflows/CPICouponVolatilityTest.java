/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.cashflows;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CPICoupon;
import org.jquantlib.cashflow.CPICouponPricer;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.CPI;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.termstructures.volatilities.inflation.CPIVolatilitySurface;
import org.jquantlib.termstructures.volatilities.inflation.ConstantCPIVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.UnitedKingdom;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Caplets and floorlets of a CPI coupon whose fixing is not known yet. Reference:
 * {@code cpp/probes/cashflows/cpi_coupon_volatility_probe.cpp}.
 */
public class CPICouponVolatilityTest {

    private final Date savedDate = new Settings().evaluationDate().clone();

    @After
    public void restoreSettings() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    private static final class Pricer extends CPICouponPricer {

        private double[] arguments;
        private int updates;

        Pricer(final Handle<YieldTermStructure> nominal) {
            super(nominal);
        }

        Pricer(final Handle<CPIVolatilitySurface> volatility, final Handle<YieldTermStructure> nominal) {
            super(volatility, nominal);
        }

        @Override
        public void update() {
            ++updates;
            super.update();
        }

        @Override
        protected double optionletPriceImp(final Option.Type type, final double strike, final double forward,
                final double stdDev) {
            arguments = new double[] {type == Option.Type.Call ? 1 : -1, strike, forward, stdDev};
            return forward + stdDev;
        }
    }

    @Test
    public void futureFixing() {
        final JSONObject cpp = (JSONObject) ReferenceReader.load("cashflows/cpi_coupon_volatility")
                .getCase("CPI coupon").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(13, Month.August, 2007);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();
        final Period lag = new Period(3, TimeUnit.Months);
        final UKRPI rpi = new UKRPI(new Handle<ZeroInflationTermStructure>(new InterpolatedZeroInflationCurve<>(
                Linear.class, today, new Date[] {new Date(1, Month.May, 2007), new Date(13, Month.August, 2017)},
                new double[] {0.025, 0.035}, Frequency.Monthly, dc)));
        rpi.addFixing(new Date(1, Month.May, 2007), 206.2, true);
        rpi.addFixing(new Date(1, Month.June, 2007), 207.3, true);
        final Handle<YieldTermStructure> nominal = new Handle<>(new FlatForward(today, 0.05, dc));
        final SimpleQuote vol = new SimpleQuote(0.03);
        final Handle<CPIVolatilitySurface> surface = new Handle<>(volatility(vol, dc, lag));
        final CPICoupon coupon = new CPICoupon(200.0, new Date(15, Month.August, 2010), 1000.0,
                new Date(13, Month.August, 2009), new Date(13, Month.August, 2010), rpi, lag,
                CPI.InterpolationType.Flat, dc, 0.02);

        final Pricer p = new Pricer(surface, nominal);
        p.initialize(coupon);
        check.value("caplet rate", cpp.get("caplet rate"), () -> p.capletRate(1.05));
        check.values("caplet arguments", cpp.get("caplet arguments"), () -> p.arguments);
        check.value("floorlet rate", cpp.get("floorlet rate"), () -> p.floorletRate(1.01));
        check.values("floorlet arguments", cpp.get("floorlet arguments"), () -> p.arguments);
        check.value("caplet price", cpp.get("caplet price"), () -> p.capletPrice(1.05));
        check.value("floorlet price", cpp.get("floorlet price"), () -> p.floorletPrice(1.01));
        vol.setValue(0.04);
        p.capletRate(1.05);
        check.values("arguments after a change", cpp.get("arguments after a change"), () -> p.arguments);

        final Pricer without = new Pricer(nominal);
        without.initialize(coupon);
        check.same("empty at first", cpp.get("empty at first"), () -> without.capletVolatility().empty());
        check.error("no volatility", cpp.get("no volatility"), () -> without.capletRate(1.05));
        check.error("empty volatility", cpp.get("empty volatility"), () -> without.setCapletVolatility(new Handle<>()));
        without.setCapletVolatility(surface);
        check.same("empty after setting", cpp.get("empty after setting"), () -> without.capletVolatility().empty());
        check.value("rate after setting", cpp.get("caplet rate after setting"), () -> without.capletRate(1.05));

        final RelinkableHandle<CPIVolatilitySurface> link = new RelinkableHandle<>();
        final Pricer linked = new Pricer(link, nominal);
        link.linkTo(surface.currentLink());
        check.same("updates of a linked one", cpp.get("updates of a linked one"), () -> linked.updates);
        final Pricer later = new Pricer(nominal);
        later.setCapletVolatility(link);
        link.linkTo(volatility(vol, dc, lag));
        check.same("updates of one set later", cpp.get("updates of one set later"), () -> later.updates);

        final Pricer rates = new Pricer(surface, new Handle<>());
        rates.initialize(coupon);
        check.value("rate without discount", cpp.get("rate without discount"), () -> rates.capletRate(1.05));
        check.error("price without discount", cpp.get("price without discount"), () -> rates.capletPrice(1.05));

        final CPICouponPricer base = new CPICouponPricer(surface, nominal);
        base.initialize(coupon);
        check.error("base pricer", cpp.get("base pricer"), () -> base.capletRate(1.05));
        check.assertNoDifference();
    }

    private static CPIVolatilitySurface volatility(final Quote vol, final DayCounter dc, final Period lag) {
        return new ConstantCPIVolatility(new Handle<>(vol), 0, new UnitedKingdom(),
                BusinessDayConvention.ModifiedFollowing, dc, lag, Frequency.Monthly, false);
    }
}
