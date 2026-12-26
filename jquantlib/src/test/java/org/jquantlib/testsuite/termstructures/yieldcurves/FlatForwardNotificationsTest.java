/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.yieldcurves;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * How often a flat curve, which is a lazy object, tells its observers of a change, whether it is calculated afterwards and
 * what it gives, also to an observer that asks while it is told, against C++.
 *
 * <p>Reference: {@code migration-harness/cpp/probes/termstructures/yield/flat_forward_notifications_probe.cpp}.
 */
public class FlatForwardNotificationsTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/yield/flat_forward_notifications");
    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final Date MATURITY = new Date(18, Month.September, 2017);

    private final Settings settings = new Settings();
    private final Date savedDate = settings.evaluationDate().clone();
    private final ReferenceCheck check = new ReferenceCheck();

    private static final class Listener implements Observer {
        private final FlatForward asked;
        private int told;
        private final List<Double> seen = new ArrayList<>();

        private Listener(final FlatForward asked) {
            this.asked = asked;
        }

        @Override
        public void update() {
            ++told;
            if (asked != null) {
                seen.add(asked.discount(MATURITY));
            }
        }
    }

    private final class Market {
        private final SimpleQuote rate = new SimpleQuote(0.03);
        private final RelinkableHandle<Quote> handle = new RelinkableHandle<>();

        private FlatForward curve(final String kind) {
            if (!kind.equals("empty handle")) {
                handle.linkTo(rate);
            }
            return switch (kind) {
            case "moving" -> new FlatForward(2, new Target(), handle, new Actual365Fixed(), Compounding.Compounded,
                    Frequency.Semiannual);
            case "moving, no quote" -> new FlatForward(2, new Target(), 0.03, new Actual365Fixed());
            case "no quote" -> new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed());
            case "fixed", "empty handle" -> new FlatForward(TODAY.clone(), (Handle<Quote>) handle, new Actual365Fixed());
            default -> throw new IllegalArgumentException(kind);
            };
        }

        private void change(final FlatForward curve, final String what) {
            switch (what) {
            case "quote" -> rate.setValue(rate.value() * 1.1);
            case "no value" -> rate.reset();
            case "value again" -> rate.setValue(0.05);
            case "link" -> handle.linkTo(rate);
            case "next day" -> settings.setEvaluationDate(settings.evaluationDate().add(1));
            case "update" -> curve.update();
            case "freeze" -> curve.freeze();
            case "unfreeze" -> curve.unfreeze();
            case "recalculate" -> curve.recalculate();
            case "always forward" -> curve.alwaysForwardNotifications();
            case "forward first only" -> curve.forwardFirstNotificationOnly();
            default -> throw new IllegalArgumentException(what);
            }
        }
    }

    @After
    public void restoreDate() {
        settings.setEvaluationDate(savedDate);
    }

    @Test
    public void notificationsAndValues() {
        for (final String name : REFERENCE.caseNames()) {
            final ReferenceReader.Case c = REFERENCE.getCase(name);
            final JSONObject inputs = c.inputs();
            final JSONArray expected = (JSONArray) c.expectedRaw();
            settings.setEvaluationDate(TODAY.clone());
            final Market market = new Market();
            final FlatForward curve;
            try {
                curve = market.curve(inputs.getString("curve"));
            } catch (final RuntimeException e) {
                check.same(name + ", constructor", "no error", e::toString);
                continue;
            }
            final Listener listener = new Listener(inputs.getBoolean("asks") ? curve : null);
            curve.addObserver(listener);
            check.same(name + ", new", expected.get(0), curve::isCalculated);
            final JSONArray steps = inputs.getJSONArray("steps");
            for (int i = 0; i < steps.length(); ++i) {
                final String what = steps.getString(i);
                final JSONObject cpp = expected.getJSONObject(i + 1);
                final String step = name + ", " + (i + 1) + " " + what;
                listener.told = 0;
                listener.seen.clear();
                if (what.equals("ask") && cpp.has("value")) {
                    check.value(step, cpp.get("value"), () -> curve.discount(MATURITY));
                } else {
                    final Runnable run = what.equals("ask") ? () -> curve.discount(MATURITY)
                            : () -> market.change(curve, what);
                    if (cpp.has("error")) {
                        check.error(step, cpp.get("error"), run);
                    } else {
                        run.run();
                    }
                }
                check.same(step + ", told", cpp.get("told"), () -> listener.told);
                check.values(step + ", seen", cpp.get("seen"),
                        () -> listener.seen.stream().mapToDouble(Double::doubleValue).toArray());
                check.same(step + ", calculated", cpp.get("calculated"), curve::isCalculated);
            }
        }
        check.assertNoDifference();
    }
}
