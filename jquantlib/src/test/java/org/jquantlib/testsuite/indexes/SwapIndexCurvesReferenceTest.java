package org.jquantlib.testsuite.indexes;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.ChfLiborSwapIsdaFix;
import org.jquantlib.indexes.EurLiborSwapIfrFix;
import org.jquantlib.indexes.EurLiborSwapIsdaFixA;
import org.jquantlib.indexes.EurLiborSwapIsdaFixB;
import org.jquantlib.indexes.EuriborSwapIfrFix;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.EuriborSwapIsdaFixB;
import org.jquantlib.indexes.GbpLiborSwapIsdaFix;
import org.jquantlib.indexes.JpyLiborSwapIsdaFixAm;
import org.jquantlib.indexes.JpyLiborSwapIsdaFixPm;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.UsdLiborSwapIsdaFixAm;
import org.jquantlib.indexes.UsdLiborSwapIsdaFixPm;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Swap indexes with and without a discount curve of their own, against C++. Reference:
 * {@code migration-harness/cpp/probes/indexes/swap_index_curves_probe.cpp}.
 */
public class SwapIndexCurvesReferenceTest {

    private static final Date TODAY = new Date(29, Month.January, 2026);

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Map<String, BiFunction<Period, Handle<YieldTermStructure>, SwapIndex>> oneCurve = new HashMap<>();
    private final Map<String, TwoCurves> twoCurves = new HashMap<>();
    private final ReferenceCheck check = new ReferenceCheck();

    private interface TwoCurves {
        SwapIndex index(Period tenor, Handle<YieldTermStructure> forwarding, Handle<YieldTermStructure> discounting);
    }

    private void add(final String name, final BiFunction<Period, Handle<YieldTermStructure>, SwapIndex> one,
            final TwoCurves two) {
        oneCurve.put(name, one);
        twoCurves.put(name, two);
    }

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
        add("ChfLiborSwapIsdaFix", ChfLiborSwapIsdaFix::new, ChfLiborSwapIsdaFix::new);
        add("EuriborSwapIsdaFixA", EuriborSwapIsdaFixA::new, EuriborSwapIsdaFixA::new);
        add("EuriborSwapIsdaFixB", EuriborSwapIsdaFixB::new, EuriborSwapIsdaFixB::new);
        add("EuriborSwapIfrFix", EuriborSwapIfrFix::new, EuriborSwapIfrFix::new);
        add("EurLiborSwapIsdaFixA", EurLiborSwapIsdaFixA::new, EurLiborSwapIsdaFixA::new);
        add("EurLiborSwapIsdaFixB", EurLiborSwapIsdaFixB::new, EurLiborSwapIsdaFixB::new);
        add("EurLiborSwapIfrFix", EurLiborSwapIfrFix::new, EurLiborSwapIfrFix::new);
        add("GbpLiborSwapIsdaFix", GbpLiborSwapIsdaFix::new, GbpLiborSwapIsdaFix::new);
        add("JpyLiborSwapIsdaFixAm", JpyLiborSwapIsdaFixAm::new, JpyLiborSwapIsdaFixAm::new);
        add("JpyLiborSwapIsdaFixPm", JpyLiborSwapIsdaFixPm::new, JpyLiborSwapIsdaFixPm::new);
        add("UsdLiborSwapIsdaFixAm", UsdLiborSwapIsdaFixAm::new, UsdLiborSwapIsdaFixAm::new);
        add("UsdLiborSwapIsdaFixPm", UsdLiborSwapIsdaFixPm::new, UsdLiborSwapIsdaFixPm::new);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static YieldTermStructure sloped(final double first, final double last) {
        return new InterpolatedZeroCurve<Linear>(Linear.class,
                new Date[] {TODAY, TODAY.add(new Period(30, TimeUnit.Years))}, new double[] {first, last},
                new Actual365Fixed());
    }

    @Test
    public void matchesCpp() {
        final Handle<YieldTermStructure> discount = new Handle<YieldTermStructure>(sloped(0.03, 0.01));
        final Handle<YieldTermStructure> other = new Handle<YieldTermStructure>(sloped(0.02, 0.06));
        final Period tenYears = new Period(10, TimeUnit.Years);
        final ReferenceReader reference = ReferenceReader.load("indexes/swap_index_curves");
        for (final String name : reference.caseNames()) {
            if (!name.contains(" ")) {
                continue;
            }
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final String[] parts = name.split(" ");
            final Period tenor = new Period(Integer.parseInt(parts[1].replace("Y", "")), TimeUnit.Years);
            new Settings().setEvaluationDate(TODAY);
            final RelinkableHandle<YieldTermStructure> forward =
                    new RelinkableHandle<YieldTermStructure>(sloped(0.01, 0.05));
            final SwapIndex one = oneCurve.get(parts[0]).apply(tenor, forward);
            final SwapIndex two = twoCurves.get(parts[0]).index(tenor, forward, discount);
            compare(name, "one_curve", cpp, one);
            compare(name, "two_curves", cpp, two);
            compare(name, "one_curve_forward", cpp, one.clone(other));
            compare(name, "two_curves_forward", cpp, two.clone(other));
            compare(name, "one_curve_both", cpp, one.clone(other, discount));
            compare(name, "one_curve_tenor", cpp, one.clone(tenYears));
            compare(name, "two_curves_tenor", cpp, two.clone(tenYears));
            forward.linkTo(sloped(0.04, 0.02));
            compare(name, "one_curve_relinked", cpp, one);
            compare(name, "two_curves_relinked", cpp, two);
            new Settings().setEvaluationDate(TODAY.add(3));
            compare(name, "one_curve_moved", cpp, one);
            compare(name, "two_curves_moved", cpp, two);
        }
        check.assertNoDifference();
    }

    @Test
    public void overnightIndexMatchesCpp() {
        final OvernightIndexedSwapIndex index = new OvernightIndexedSwapIndex("probe",
                new Period(2, TimeUnit.Years), 2, new Europe.EURCurrency(),
                new Estr(new Handle<YieldTermStructure>(sloped(0.01, 0.05))), true, RateAveraging.Type.Simple);
        final JSONObject cpp = (JSONObject) ReferenceReader.load("indexes/swap_index_curves")
                .getCase("OvernightIndexedSwapIndex").expectedRaw();
        compare("overnight", "swap_index", cpp, index);
        check.date("overnight indexed swap maturity", cpp.get("ois_maturity"),
                () -> index.underlyingOvernightIndexedSwap(new Date(25, Month.February, 2026)).maturityDate());
        compare("overnight", "clone", cpp, index.clone(new Handle<YieldTermStructure>(sloped(0.02, 0.06))));
        check.assertNoDifference();
    }

    private void compare(final String name, final String kind, final JSONObject cpp, final SwapIndex index) {
        final JSONObject e = cpp.getJSONObject(kind);
        final String what = name + " " + kind + " ";
        final Date fixing = new Date(e.getInt("fixing_date"));
        check.same(what + "name", e.get("name"), index::name);
        check.same(what + "exogenous", e.get("exogenous"), index::exogenousDiscount);
        check.same(what + "forwarding", e.get("has_forwarding"), () -> !index.forwardingTermStructure().empty());
        check.same(what + "discounting", e.get("has_discounting"), () -> !index.discountingTermStructure().empty());
        check.value(what + "fixing", e.get("fixing"), () -> index.fixing(fixing));
        check.value(what + "npv", e.get("npv"), () -> index.underlyingSwap(fixing).NPV());
        check.value(what + "annuity", e.get("annuity"), () -> index.underlyingSwap(fixing).fixedLegBPS());
        check.date(what + "maturity", e.get("maturity"), () -> index.maturityDate(index.valueDate(fixing)));
    }
}
