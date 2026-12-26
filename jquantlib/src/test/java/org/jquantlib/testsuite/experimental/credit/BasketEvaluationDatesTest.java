/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Supplier;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.currencies.America;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.BankruptcyEvent;
import org.jquantlib.experimental.credit.BaseCorrelationLossModel;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.BilinearBaseCorrelationTermStructure;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.DefaultProbKey;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.instruments.FaceValueClaim;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.jquantlib.util.ObservableSettings;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * What is left of a basket at several evaluation dates. A refused update leaves the previous cache intact.
 * Expected values:
 * {@code migration-harness/cpp/probes/experimental/credit/basket_evaluation_dates_probe.cpp}.
 */
public class BasketEvaluationDatesTest {

    private final BasketFixture baskets = new BasketFixture();

    @After
    public void releaseBaskets() {
        baskets.close();
    }

    private static final Date START = new Date(15, Month.January, 2024);
    private static final double[] HAZARDS = {0.008, 0.015, 0.025, 0.035, 0.06};
    private static final List<Double> NOTIONALS = List.of(100.0, 150.0, 80.0, 200.0, 120.0);
    private static final String REFUSED = "could not notify one or more observers: ";

    private final Settings settings = new Settings();
    private final ReferenceCheck check = new ReferenceCheck();

    private Basket basket(final boolean defaults) {
        return basket(defaults, new FaceValueClaim());
    }

    private Basket basket(final boolean defaults, final FaceValueClaim claim) {
        final Currency usd = new America.USDCurrency();
        final DefaultProbKey key =
                new NorthAmericaCorpDefaultKey(usd, Seniority.SecDom, new Period(0, TimeUnit.Weeks), 1.0);
        final Pool pool = new Pool();
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < HAZARDS.length; i++) {
            final TreeSet<DefaultEvent> events = new TreeSet<>(Issuer.EARLIER_THAN);
            if (i == 1 && defaults) {
                events.add(new BankruptcyEvent(new Date(1, Month.March, 2024), usd, Seniority.SecDom,
                        new Date(2, Month.April, 2024), 0.35));
            }
            if (i == 3 && defaults) {
                events.add(new BankruptcyEvent(new Date(3, Month.June, 2024), usd, Seniority.SecDom, new Date(), 0.5));
            }
            names.add("N" + i);
            pool.add("N" + i, new Issuer(List.of(new Issuer.KeyCurvePair(key,
                    new Handle<>(new FlatHazardRate(START, HAZARDS[i], new Actual365Fixed())))), events), key);
        }
        return baskets.track(new Basket(START, names, NOTIONALS, pool, 0.05, 0.3, claim));
    }

    /** Numbers as doubles, whether they were written with a decimal point or not. */
    private static List<Object> numbers(final List<?> list) {
        return list.stream().map(x -> x instanceof final Number n ? (Object) n.doubleValue() : x).toList();
    }

    private void compare(final String what, final JSONObject cpp, final Supplier<?> calculated) {
        if (cpp.get(what.substring(what.indexOf('/') + 1)) instanceof final JSONArray list) {
            check.same(what, numbers(list.toList()), () -> numbers((List<?>) calculated.get()));
        } else {
            check.value(what, cpp.get(what.substring(what.indexOf('/') + 1)),
                    () -> ((Number) calculated.get()).doubleValue());
        }
    }

    private void setDateForDirectUpdate(final Date date) {
        ObservableSettings.instance().disableUpdates(false);
        try {
            settings.setEvaluationDate(date);
        } finally {
            ObservableSettings.instance().enableUpdates();
        }
    }

    @Test
    public void whatIsLeft() {
        settings.setEvaluationDate(new Date(1, Month.July, 2024));
        final Basket basket = basket(true);
        final ReferenceReader reference = ReferenceReader.load("experimental/credit/basket_evaluation_dates");
        JSONObject cpp = null;
        for (final String name : reference.caseNames()) {
            final Date date = new Date(reference.getCase(name).inputs().getLong("date"));
            final JSONObject result = (JSONObject) reference.getCase(name).expectedRaw();
            if (result.has("error")) {
                setDateForDirectUpdate(date);
                final String message = result.getString("error");
                check.error(name + "/update", message.substring(REFUSED.length()), basket::update);
                check.error(name + "/claim", message, basket.claim()::notifyObservers);
                // QuantLib v1.44.1 basket.hpp:70-90 fails before writing the first cached field.
            } else {
                settings.setEvaluationDate(date);
                cpp = result;
            }
            compare(name + "/live_list", cpp, basket::liveList);
            compare(name + "/names", cpp, basket::remainingNames);
            compare(name + "/notionals", cpp, basket::remainingNotionals);
            compare(name + "/notional", cpp, basket::remainingNotional);
            compare(name + "/settled_loss", cpp, basket::settledLoss);
            compare(name + "/cumulated_loss", cpp, basket::cumulatedLoss);
            compare(name + "/size", cpp, basket::remainingSize);
            compare(name + "/keys", cpp, () -> basket.remainingDefaultKeys().size());
            compare(name + "/attachment", cpp, basket::remainingAttachmentAmount);
            compare(name + "/detachment", cpp, basket::remainingDetachmentAmount);
        }
        check.assertNoDifference();
    }

    private static BaseCorrelationLossModel baseModel() {
        final Handle<Quote> quote = new Handle<>(new SimpleQuote(0.3));
        final List<List<Handle<Quote>>> quotes = Collections.nCopies(2, Collections.nCopies(2, quote));
        final BilinearBaseCorrelationTermStructure surface = new BilinearBaseCorrelationTermStructure(0,
                new NullCalendar(), BusinessDayConvention.Unadjusted,
                List.of(new Period(1, TimeUnit.Years), new Period(5, TimeUnit.Years)), List.of(0.05, 0.4), quotes,
                new Actual365Fixed());
        return new BaseCorrelationLossModel(new Handle<>(surface), Collections.nCopies(5, 0.4));
    }

    private Basket withBaseCorrelation() {
        final Basket basket = basket(false);
        basket.setLossModel(baseModel());
        return basket;
    }

    @Test
    public void closingTheModelAndBasketPreservesOtherClaimsAndDateObservers() {
        try (SavedSettings saved = new SavedSettings()) {
            settings.setEvaluationDate(START);
            final FaceValueClaim claim = new FaceValueClaim();
            final Basket live = basket(false, claim);
            final Basket parent = basket(false, claim);
            final BaseCorrelationLossModel model = baseModel();
            try (parent; model) {
                parent.setLossModel(model);
                parent.expectedTrancheLoss(START.add(new Period(3, TimeUnit.Years)));
                assertEquals(4, claim.countObservers());
                assertTrue(settings.evaluationDate().getObservers().contains(model));
            }
            parent.close();
            model.close();
            assertEquals(List.of(live), claim.getObservers());
            assertTrue(settings.evaluationDate().getObservers().contains(live));
            assertFalse(settings.evaluationDate().getObservers().contains(model));
            assertFalse(model.getObservers().contains(parent));
            live.close();
            settings.setEvaluationDate(START.sub(1));
        }
    }

    @Test
    public void refusedBasketDoesNotObserveLaterChanges() {
        try (SavedSettings saved = new SavedSettings()) {
            settings.setEvaluationDate(START.sub(1));
            final FaceValueClaim claim = new FaceValueClaim();
            final var refusal = assertThrows(LibraryException.class, () -> basket(false, claim));
            assertEquals("Target date lies before basket inception", refusal.getMessage());
            settings.setEvaluationDate(START.sub(2));
            claim.notifyObservers();
            assertEquals(0, claim.countObservers());
        }
    }

    @Test
    public void restoreEarlierDateAfterBasketAndSubBasketsLeaveScope() {
        try (SavedSettings saved = new SavedSettings()) {
            settings.setEvaluationDate(START.sub(1));
            final List<Observer> family;
            try (SavedSettings earlier = new SavedSettings(); baskets) {
                settings.setEvaluationDate(new Date(1, Month.July, 2024));
                final Basket parent = withBaseCorrelation();
                parent.expectedTrancheLoss(START.add(new Period(3, TimeUnit.Years)));
                family = parent.claim().getObservers();
                assertEquals(3, family.size());
                assertTrue(settings.evaluationDate().getObservers().containsAll(family));
            }
            assertEquals(START.sub(1), settings.evaluationDate());
            assertTrue(Collections.disjoint(family, settings.evaluationDate().getObservers()));
        }
    }

    /** A date roll keeps the sub-baskets. Reassigning the model releases both old sub-baskets. */
    @Test
    public void replacedBasketsDoNotObserve() {
        settings.setEvaluationDate(new Date(1, Month.July, 2024));
        final Basket basket = basket(false);
        final Basket other = basket(false);
        final BaseCorrelationLossModel model = baseModel();
        basket.setLossModel(model);
        final Date horizon = START.add(new Period(3, TimeUnit.Years));
        basket.expectedTrancheLoss(horizon);
        // The date holds weak references. Keep the live baseline reachable so a collection
        // of unrelated observers cannot mask a leak or change the comparison.
        final List<Observer> initial = settings.evaluationDate().getObservers();
        for (int i = 0; i < 10; ++i) {
            final List<Observer> previous = basket.claim().getObservers();
            assertEquals("parent and two sub-baskets", 3, previous.size());
            assertTrue(previous.contains(basket));
            settings.setEvaluationDate(new Date(2 + i, Month.July, 2024));
            basket.expectedTrancheLoss(horizon);
            assertEquals(previous, basket.claim().getObservers());
            other.setLossModel(model);
            other.expectedTrancheLoss(horizon);
            assertEquals(List.of(basket), basket.claim().getObservers());
            basket.setLossModel(model);
            basket.expectedTrancheLoss(horizon);
            assertEquals(List.of(other), other.claim().getObservers());
            final List<Observer> current = settings.evaluationDate().getObservers();
            final List<Observer> active = basket.claim().getObservers();
            assertEquals("observers of the evaluation date", initial.size(), current.size());
            assertEquals("observers of the claim", 3, active.size());
            assertTrue(current.containsAll(active));
            assertTrue(active.contains(basket));
            for (final Observer old : previous) {
                if (old != basket) {
                    assertFalse("replaced basket still observes date", current.contains(old));
                    assertFalse("replaced basket still observes claim", active.contains(old));
                }
            }
        }
        Reference.reachabilityFence(initial);
    }

    @Test
    public void updateRefusesBeforeInceptionWithoutLogging() {
        settings.setEvaluationDate(new Date(1, Month.July, 2024));
        final Basket basket = withBaseCorrelation();
        basket.expectedTrancheLoss(START.add(new Period(3, TimeUnit.Years)));
        final PrintStream before = System.err;
        final ByteArrayOutputStream printed = new ByteArrayOutputStream();
        System.setErr(new PrintStream(printed, true));
        try {
            setDateForDirectUpdate(new Date(10, Month.January, 2024));
            for (final Observer observer : basket.claim().getObservers()) {
                check.error("basket update", "Target date lies before basket inception", observer::update);
            }
        } finally {
            System.setErr(before);
        }
        assertEquals("", printed.toString());
        check.error("explicit recalculation", "Target date lies before basket inception", basket::recalculate);
        check.error("expected tranche loss", "Target date lies before basket inception",
                () -> basket.expectedTrancheLoss(START.add(new Period(3, TimeUnit.Years))));
        settings.setEvaluationDate(new Date(1, Month.July, 2024));
        check.assertNoDifference();
    }
}
