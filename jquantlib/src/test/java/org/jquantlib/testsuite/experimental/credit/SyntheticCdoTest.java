/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.GaussianLHPLossModel;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.MidPointCdoEngine;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.RecoveryRateQuote;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.credit.SyntheticCdo;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * SyntheticCdo with the midpoint engine and the Gaussian LHP loss model against C++. Reference:
 * {@code migration-harness/cpp/probes/credit/synthetic_cdo_probe.cpp}.
 */
public class SyntheticCdoTest {

    private final BasketFixture baskets = new BasketFixture();

    private static final ReferenceReader REFERENCE = ReferenceReader.load("credit/synthetic_cdo");
    private static final Date INCEPTION = new Date(15, Month.June, 2010);
    private static final double[] NOTIONALS = {100.0, 150.0, 80.0, 120.0, 50.0};
    private static final double[] HAZARD_RATES = {0.01, 0.02, 0.015, 0.005, 0.03};
    private static final double[] RECOVERIES = {0.4, 0.3, 0.5, 0.4, 0.25};

    private final Date savedEvaluationDate = new Settings().evaluationDate().clone();

    @Before
    public void setEvaluationDate() {
        new Settings().setEvaluationDate(INCEPTION);
    }

    @After
    public void restoreEvaluationDate() {
        baskets.close();
        new Settings().setEvaluationDate(savedEvaluationDate);
    }

    /** The tranche on the basket of the probe. */
    private final class Setup {
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(INCEPTION, 0.03, new Actual365Fixed()));
        final Basket basket;
        final SyntheticCdo cdo;

        Setup(final Protection.Side side, final double attachment, final double detachment, final double upfront,
                final double running, final Double notional) {
            final Pool pool = new Pool();
            final List<String> names = new ArrayList<>();
            final List<Double> notionals = new ArrayList<>();
            for (int i = 0; i < NOTIONALS.length; i++) {
                final Handle<DefaultProbabilityTermStructure> defaults = new Handle<DefaultProbabilityTermStructure>(
                        new FlatHazardRate(INCEPTION, HAZARD_RATES[i], new Actual365Fixed()));
                final Issuer issuer = new Issuer(
                        List.of(new Issuer.KeyCurvePair(key(new Period(0, TimeUnit.Weeks), 10.0), defaults)),
                        new TreeSet<DefaultEvent>(Issuer.EARLIER_THAN));
                names.add("issuer-" + i);
                notionals.add(NOTIONALS[i]);
                pool.add(names.get(i), issuer, key(new Period(), 1.0));
            }
            basket = baskets.track(new Basket(INCEPTION, names, notionals, pool, attachment, detachment));
            final Schedule schedule = new MakeSchedule().from(INCEPTION).to(new Date(15, Month.June, 2015))
                    .withTenor(new Period(3, TimeUnit.Months)).withCalendar(new Target()).schedule();
            cdo = new SyntheticCdo(basket, side, schedule, upfront, running, new Actual360(),
                    BusinessDayConvention.Following, notional);
            cdo.setPricingEngine(new MidPointCdoEngine(curve));
        }

        private static NorthAmericaCorpDefaultKey key(final Period grace, final double amount) {
            return new NorthAmericaCorpDefaultKey(new EURCurrency(), Seniority.SeniorSec, grace, amount);
        }
    }

    @Test
    public void followsTheQuotesOfTheLossModel() {
        final SimpleQuote first = new SimpleQuote(0.2);
        final SimpleQuote second = new SimpleQuote(0.35);
        final RelinkableHandle<Quote> correlation = new RelinkableHandle<Quote>(first);
        final List<RecoveryRateQuote> quotes = new ArrayList<>();
        final List<Handle<RecoveryRateQuote>> handles = new ArrayList<>();
        for (final double recovery : RECOVERIES) {
            quotes.add(new RecoveryRateQuote(recovery));
            handles.add(new Handle<RecoveryRateQuote>(quotes.get(quotes.size() - 1)));
        }
        final Setup s = new Setup(Protection.Side.Seller, 0.03, 0.12, 0.0, 0.05, null);
        s.basket.setLossModel(new GaussianLHPLossModel(correlation, handles, true));

        checkQuotes("0_start", s);
        first.setValue(0.5);
        checkQuotes("1_correlation_changed", s);
        correlation.linkTo(second);
        checkQuotes("2_correlation_relinked", s);
        second.setValue(0.05);
        checkQuotes("3_new_correlation_changed", s);
        quotes.get(1).setValue(0.6);
        checkQuotes("4_recovery_changed", s);
    }

    @Test
    public void impliesTheCorrelation() {
        int cases = 0;
        for (final String name : REFERENCE.caseNames()) {
            if (name.startsWith("implied/")) {
                checkImplied(name);
                cases++;
            }
        }
        assertEquals(14, cases);
    }

    private void checkImplied(final String name) {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        new Settings().setEvaluationDate(new Date(in.getInt("evaluation_date")));
        final Setup s = new Setup(in.getBoolean("buyer") ? Protection.Side.Buyer : Protection.Side.Seller,
                in.getDouble("attachment"), in.getDouble("detachment"), in.getDouble("upfront"),
                in.getDouble("running"), in.isNull("notional") ? null : in.getDouble("notional"));
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(INCEPTION, in.getDouble("discount_rate"), new Actual365Fixed()));
        final List<Double> recoveries = Arrays.stream(RECOVERIES).boxed().toList();
        final double target = in.getDouble("target");
        final double accuracy = in.getDouble("accuracy");
        if (!cpp.getString("error").isEmpty()) {
            final LibraryException e = assertThrows(name, LibraryException.class,
                    () -> s.cdo.implicitCorrelation(recoveries, curve, target, accuracy));
            assertTrue(e.getMessage(), e.getMessage().startsWith("root not bracketed"));
        } else {
            // the accuracy of 1e-3 is the default
            check(name, accuracy == 1.0e-3 ? s.cdo.implicitCorrelation(recoveries, curve)
                    : s.cdo.implicitCorrelation(recoveries, curve, target, accuracy), cpp.getDouble("correlation"));
        }
        checkPrices(name, s.cdo, cpp.getJSONObject("prices"));
    }

    private static void checkQuotes(final String name, final Setup s) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("quotes/" + name).expectedRaw();
        final Date date = new Date(15, Month.June, 2013);
        checkPrices(name, s.cdo, cpp);
        check(name + " probOverLoss", s.basket.probOverLoss(date, 0.3), cpp.getDouble("over_loss"));
        check(name + " percentile", s.basket.percentile(date, 0.97), cpp.getDouble("percentile"));
        check(name + " expectedShortfall", s.basket.expectedShortfall(date, 0.9), cpp.getDouble("shortfall"));
        check(name + " recoveryRate", s.basket.recoveryRate(date, 1), cpp.getDouble("recovery"));
    }

    private static void checkPrices(final String name, final SyntheticCdo cdo, final JSONObject cpp) {
        // both are differences of the legs, which cancel at the implied correlation
        final double legs = 1.0e-12 * Math.abs(cpp.getDouble("premium"));
        assertEquals(name + " NPV", cpp.getDouble("npv"), cdo.NPV(), legs);
        assertTight(name + " fairUpfrontPremium", cpp.getDouble("fair_upfront"), cdo.fairUpfrontPremium(), legs / cdo.remainingNotional());
        check(name + " premiumValue", cdo.premiumValue(), cpp.getDouble("premium"));
        check(name + " protectionValue", cdo.protectionValue(), cpp.getDouble("protection"));
        check(name + " fairPremium", cdo.fairPremium(), cpp.getDouble("fair_premium"));
        check(name + " leverageFactor", cdo.leverageFactor(), cpp.getDouble("leverage"));
        final JSONArray losses = cpp.getJSONArray("tranche_losses");
        assertEquals(losses.length(), cdo.expectedTrancheLoss().size());
        for (int i = 0; i < losses.length(); i++) {
            check(name + " expectedTrancheLoss " + i, cdo.expectedTrancheLoss().get(i), losses.getDouble(i));
        }
    }

    private static void check(final String what, final double java, final double cpp) {
        assertTrue(what + " " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }
}
