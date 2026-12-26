/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;

import org.jquantlib.Settings;
import org.jquantlib.experimental.volatility.ZabrSmileSection.Evaluation;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.SabrInterpolatedSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.ZabrInterpolatedSmileSection;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The SABR and ZABR smile sections on quotes that change: the values after each change and how often the sections notify
 * their observers. Reference:
 * {@code migration-harness/cpp/probes/termstructures/volatility/interpolated_sections_on_quotes_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class InterpolatedSectionsOnQuotesTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/interpolated_sections_on_quotes");
    private static final double[] STRIKES = {0.015, 0.031, 0.05};

    private final String name;
    private final JSONObject cpp;
    private final ReferenceCheck check = new ReferenceCheck();
    private int notified;

    public InterpolatedSectionsOnQuotesTest(final String name) {
        this.name = name;
        this.cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Test
    public void followsItsQuotes() {
        final Date today = new Date(15, 1, 2024);
        new Settings().setEvaluationDate(today.clone());
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final boolean floating = in.getBoolean("floating");
        final JSONArray given = in.getJSONArray("strikes");
        final double[] strikes = new double[given.length()];
        for (int i = 0; i < strikes.length; ++i) {
            strikes[i] = given.getDouble(i);
        }
        final SimpleQuote forward = new SimpleQuote(0.03);
        final SimpleQuote atm = new SimpleQuote(0.18);
        final List<SimpleQuote> quotes = new ArrayList<>();
        final List<Handle<Quote>> vols = new ArrayList<>();
        for (final double v : new double[] {0.225, 0.190, 0.178, 0.163, 0.166}) {
            quotes.add(new SimpleQuote(floating ? v - 0.18 : v));
            vols.add(new Handle<>(quotes.getLast()));
        }
        final Section s = section(today.add(new Period(18, TimeUnit.Months)), new Handle<>(forward), strikes, floating,
                new Handle<>(atm), vols);
        final Observer counter = () -> ++notified;
        s.section.addObserver(counter);

        forward.setValue(0.0305);
        check.same("before the first", cpp.get("before_the_first"), () -> notified);
        forward.setValue(0.03);
        compare("first", s);
        forward.setValue(0.032);
        forward.setValue(0.031);
        compare("forward", s);
        atm.setValue(0.19);
        compare("atm", s);
        quotes.get(1).setValue(quotes.get(1).value() + 0.01);
        compare("volatility", s);
        quotes.get(0).reset();
        compare("without_first", s);
        s.freeze.run();
        forward.setValue(0.029);
        compare("frozen", s);
        s.unfreeze.run();
        compare("unfrozen", s);
        new Settings().setEvaluationDate(today.add(new Period(3, TimeUnit.Months)));
        compare("later", s);
        check.assertNoDifference();
    }

    /** The two classes have no common base with their parameters. */
    private record Section(SmileSection section, DoubleSupplier alpha, DoubleSupplier nu, DoubleSupplier rho,
            DoubleSupplier rmsError, DoubleSupplier maxError, Runnable freeze, Runnable unfreeze) {
    }

    private Section section(final Date expiry, final Handle<Quote> forward, final double[] strikes,
            final boolean floating, final Handle<Quote> atm, final List<Handle<Quote>> vols) {
        if (name.startsWith("sabr")) {
            final boolean fixed = name.contains("fixed");
            final SabrInterpolatedSmileSection s = new SabrInterpolatedSmileSection(expiry, forward, strikes, floating,
                    atm, vols, 0.028, 0.55, 0.30, -0.10, fixed, true, fixed, fixed, true, null, null, null, 0.0);
            return new Section(s, s::alpha, s::nu, s::rho, s::rmsError, s::maxError, s::freeze, s::unfreeze);
        }
        final Evaluation evaluation =
                name.contains("normal fixed") && !name.contains("lognormal") ? Evaluation.ShortMaturityNormal
                        : Evaluation.ShortMaturityLognormal;
        final ZabrInterpolatedSmileSection s = new ZabrInterpolatedSmileSection(expiry, forward, strikes, floating, atm,
                vols, 0.028, 0.55, 0.30, -0.10, 0.9, true, true, true, true, true, true, null, null, null, evaluation);
        return new Section(s, s::alpha, s::nu, s::rho, s::rmsError, s::maxError, s::freeze, s::unfreeze);
    }

    private void compare(final String step, final Section s) {
        final JSONObject expected = cpp.getJSONObject(step);
        final int count = notified;
        notified = 0;
        check.same(step + ": notified", expected.get("notified"), () -> count);
        // C++'s own fit moves by 6e-11 when the forward and a strike change by their last bit, and the port's by 2e-10
        final double tolerance = name.contains("fitted") ? 1.0e-9 : 1.0e-12;
        check.value(step + ": exercise time", expected.get("exercise_time"), s.section::exerciseTime);
        check.value(step + ": min strike", expected.get("min_strike"), s.section::minStrike);
        check.value(step + ": max strike", expected.get("max_strike"), s.section::maxStrike);
        check.value(step + ": atm level", expected.get("atm_level"), s.section::atmLevel);
        check.value(step + ": alpha", expected.get("alpha"), tolerance, s.alpha);
        check.value(step + ": nu", expected.get("nu"), tolerance, s.nu);
        check.value(step + ": rho", expected.get("rho"), tolerance, s.rho);
        check.value(step + ": rms error", expected.get("rms_error"), tolerance, s.rmsError);
        check.value(step + ": max error", expected.get("max_error"), tolerance, s.maxError);
        for (int i = 0; i < STRIKES.length; ++i) {
            final double strike = STRIKES[i];
            check.value(step + ": volatility at " + strike, expected.getJSONArray("volatility").get(i), tolerance,
                    () -> s.section.volatility(strike));
            check.value(step + ": variance at " + strike, expected.getJSONArray("variance").get(i), tolerance,
                    () -> s.section.variance(strike));
        }
    }
}
