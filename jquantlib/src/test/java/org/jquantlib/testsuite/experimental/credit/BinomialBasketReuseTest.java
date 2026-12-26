package org.jquantlib.testsuite.experimental.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.AtomicDefault;
import org.jquantlib.experimental.credit.BankruptcyEvent;
import org.jquantlib.experimental.credit.Basket;
import org.jquantlib.experimental.credit.BasketFixture;
import org.jquantlib.experimental.credit.BinomialLossModel;
import org.jquantlib.experimental.credit.ConstantLossLatentModel;
import org.jquantlib.experimental.credit.DefaultEvent;
import org.jquantlib.experimental.credit.DefaultType;
import org.jquantlib.experimental.credit.FailureToPayEvent;
import org.jquantlib.experimental.credit.Issuer;
import org.jquantlib.experimental.credit.LatentModel.IntegrationType;
import org.jquantlib.experimental.credit.NorthAmericaCorpDefaultKey;
import org.jquantlib.experimental.credit.Pool;
import org.jquantlib.experimental.credit.Restructuring;
import org.jquantlib.experimental.credit.Seniority;
import org.jquantlib.experimental.math.GaussianCopulaPolicy;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.junit.Test;

public class BinomialBasketReuseTest {

    private final BasketFixture baskets = new BasketFixture();

    private static final Date START = new Date(15, Month.June, 2010);
    private static final Date HORIZON = new Date(15, Month.June, 2015);

    private Basket basket(final double attachment, final double detachment) {
        final Pool pool = new Pool();
        final EURCurrency eur = new EURCurrency();
        final Seniority seniority = Seniority.SeniorSec;
        final var key = new NorthAmericaCorpDefaultKey(eur, seniority, new Period(30, TimeUnit.Days), 10);
        final List<String> names = new ArrayList<>();
        final double[] hazards = {0.03, 0.06, 0.045, 0.015, 0.09};
        for (int i = 0; i < hazards.length; ++i) {
            final var events = new TreeSet<DefaultEvent>(Issuer.EARLIER_THAN);
            switch (i) {
                case 0 -> events.add(new DefaultEvent(new Date(16, Month.May, 2016),
                        new DefaultType(AtomicDefault.Type.Restructuring, Restructuring.CR), eur, seniority,
                        new Date(15, Month.June, 2016), 0.35));
                case 1 -> events.add(new BankruptcyEvent(new Date(20, Month.December, 2010), eur, seniority,
                        new Date(20, Month.January, 2011), 0.25));
                case 2 -> {
                    events.add(new BankruptcyEvent(new Date(20, Month.July, 2010), new USDCurrency(), seniority,
                            new Date(20, Month.August, 2010), 0.25));
                    events.add(new FailureToPayEvent(new Date(20, Month.August, 2010), eur, seniority, 5,
                            new Date(20, Month.September, 2010), 0.25));
                }
                case 3 -> events.add(new FailureToPayEvent(new Date(10, Month.March, 2011), eur, seniority, 100,
                        new Date(), 0.4));
                case 4 -> events.add(new BankruptcyEvent(new Date(1, Month.June, 2010), eur, seniority,
                        new Date(1, Month.July, 2010), 0.1));
            }
            names.add("issuer-" + i);
            final var curve = new FlatHazardRate(START, hazards[i], new Actual365Fixed());
            pool.add(names.get(i), new Issuer(List.of(new Issuer.KeyCurvePair(key, new Handle<>(curve))), events), key);
        }
        final Basket basket = baskets.track(new Basket(START, names, List.of(100., 150., 80., 120., 50.),
                pool, attachment, detachment));
        final var weights = List.of(List.of(0.5), List.of(0.4), List.of(0.6), List.of(0.3), List.of(0.55));
        basket.setLossModel(new BinomialLossModel<>(new ConstantLossLatentModel<>(weights,
                List.of(0.4, 0.3, 0.5, 0.4, 0.25), new GaussianCopulaPolicy(weights), IntegrationType.GaussianQuadrature)));
        return basket;
    }

    @Test
    public void binomialLimitsSurviveDefaultsOnTheSameBasket() {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            // QuantLib v1.44.1 defaultlossmodel.hpp:150-155. Each pair is fresh then reused.
            final CppComparison check = new CppComparison();
            compare(check, 0.0, 0.2, new double[][] {
                    {6.227570014399853, 6.227570014399853}, {112.5, 143.92644415284303},
                    {112.5, 143.92644415284303}, {112.5, 139.44610442778071}});
            compare(check, 0.05, 0.4, new double[][] {
                    {4.2259674102063745, 4.2259674102063745}, {114.14803072635593, 135.06489407718789},
                    {114.14803072635593, 135.06489407718789}, {113.06460859169832, 129.02643383294651}});
            compare(check, 0.3, 1.0, new double[][] {
                    {0.046481973513656016, 0.046481973513656016}, {112.99858410551109, 112.99858410551109},
                    {112.99858410551109, 112.99858410551109}, {112.5, 112.5}});
            check.verify();
        }
    }

    private void compare(final CppComparison check, final double attachment, final double detachment,
            final double[][] expected) {
        final Settings settings = new Settings();
        settings.setEvaluationDate(START);
        final Basket reused = basket(attachment, detachment);
        final Date[] dates = {START, new Date(21, Month.December, 2010), new Date(21, Month.March, 2011),
                new Date(20, Month.June, 2011)};
        for (int i = 0; i < dates.length; ++i) {
            settings.setEvaluationDate(dates[i]);
            final Date horizon = i == 0 ? new Date(1, Month.December, 2010) : HORIZON;
            final Basket fresh = basket(attachment, detachment);
            for (final Basket b : List.of(fresh, reused)) {
                assertEquals(b.remainingSize(), b.remainingNotionals(horizon).size());
                final String state = attachment + " " + dates[i] + (b == fresh ? " fresh" : " reused");
                check.tight(state, b.expectedTrancheLoss(horizon), expected[i][b == fresh ? 0 : 1]);
            }
            if (i == 1 && attachment == 0.0) {
                assertEquals(112.5, reused.settledLoss(), 0.0);
                assertEquals(100, reused.remainingAttachmentAmount(), 0.0);
                assertEquals(100, reused.remainingDetachmentAmount(), 0.0);
            }
        }
    }

    @Test
    public void assignmentBeforeBasketInception() {
        try (SavedSettings saved = new SavedSettings(); baskets) {
            final Settings settings = new Settings();
            settings.setEvaluationDate(START);
            final Basket b = basket(0, 0.2);
            b.expectedTrancheLoss(new Date(1, Month.December, 2010));
            settings.setEvaluationDate(new Date(21, Month.December, 2010));
            b.expectedTrancheLoss(HORIZON);
            final double previous = b.remainingNotional();
            final var error = assertThrows(LibraryException.class,
                    () -> settings.setEvaluationDate(START.sub(1)));
            assertEquals("could not notify one or more observers: Target date lies before basket inception",
                    error.getMessage());
            assertEquals(START.sub(1), settings.evaluationDate());
            assertEquals(previous, b.remainingNotional(), 0.0);
        }
    }
}
