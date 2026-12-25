/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/** The engine of MakeVanillaSwap never counts what is paid today, see vanilla_swap_paid_today_probe. */
public class VanillaSwapPaidTodayTest {

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final boolean savedEvents = new Settings().includeReferenceDateEvents();

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setIncludeReferenceDateEvents(savedEvents);
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void npvMatchesCpp() {
        final Date today = new Date(7, Month.January, 2026);
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        final Handle<YieldTermStructure> forecast = new Handle<>(new FlatForward(today, 0.031, new Actual365Fixed()));
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(today, 0.027, new Actual365Fixed()));
        final IborIndex euribor = new Euribor(new Period(6, TimeUnit.Months), forecast);
        euribor.addFixing(new Date(3, Month.January, 2025), 0.021);
        euribor.addFixing(new Date(3, Month.July, 2025), 0.022);
        euribor.addFixing(new Date(5, Month.January, 2026), 0.023);
        final JSONObject cpp = (JSONObject) ReferenceReader.load("instruments/vanilla_swap_paid_today")
                .getCase("npv").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        for (final boolean include : new boolean[] { false, true }) {
            new Settings().setIncludeReferenceDateEvents(include);
            final String name = include ? "included" : "left_out";
            final JSONObject expected = cpp.getJSONObject(name);
            check.value(name + " index curve", expected.get("index_curve"), () -> swap(euribor).value().NPV());
            check.value(name + " discount curve", expected.get("discount_curve"),
                    () -> swap(euribor).withDiscountingTermStructure(discount).value().NPV());
            check.value(name + " given engine", expected.get("given_engine"),
                    () -> swap(euribor).withPricingEngine(new DiscountingSwapEngine(discount)).value().NPV());
            check.value(name + " fair rate", expected.get("fair_rate"),
                    () -> new MakeVanillaSwap(new Period(5, TimeUnit.Years), euribor)
                            .withEffectiveDate(new Date(7, Month.January, 2025))
                            .withDiscountingTermStructure(discount).value().fixedRate());
        }
        check.assertNoDifference();
    }

    private static MakeVanillaSwap swap(final IborIndex index) {
        return new MakeVanillaSwap(new Period(5, TimeUnit.Years), index, 0.03)
                .withEffectiveDate(new Date(7, Month.January, 2025)).withNominal(100.0);
    }
}
