/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.experimental.volatility;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.experimental.volatility.NoArbSabrInterpolatedSmileSection;
import org.jquantlib.experimental.volatility.SviInterpolatedSmileSection;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The SVI and no-arbitrage SABR smile sections on quotes that change. Expected values:
 * {@code migration-harness/cpp/probes/experimental/volatility/xabr_sections_on_quotes_probe.cpp}.
 */
public class XabrSectionsOnQuotesTest {

    private static final double[] STRIKES = { 0.015, 0.031, 0.05 };

    private final CppComparison comparison = new CppComparison();
    private int notified;

    /** Invalid on demand. */
    private static final class Vol extends SimpleQuote {
        private boolean valid = true;

        Vol(final double value) {
            super(value);
        }

        @Override
        public boolean isValid() {
            return valid;
        }

        void invalidate() {
            valid = false;
            notifyObservers();
        }
    }

    @Test
    public void followTheirQuotes() {
        final ReferenceReader reference = ReferenceReader.load("experimental/volatility/xabr_sections_on_quotes");
        for ( final String name : reference.caseNames() ) {
            final Date today = new Date(15, Month.January, 2024);
            new Settings().setEvaluationDate(today);
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final boolean floating = in.getBoolean("floating");
            final SimpleQuote forward = new SimpleQuote(0.03);
            final SimpleQuote atm = new SimpleQuote(0.18);
            final List< Vol > quotes = new ArrayList<>();
            final List< Handle< Quote > > vols = new ArrayList<>();
            for ( final double v : new double[] { 0.225, 0.190, 0.178, 0.163, 0.166 } ) {
                quotes.add(new Vol(floating ? v - 0.18 : v));
                vols.add(new Handle<>(quotes.getLast()));
            }
            final Date expiry = today.add(new Period(18, TimeUnit.Months));
            final double[] strikes = CppComparison.numbers(in.getJSONArray("strikes"));
            final double none = Constants.NULL_REAL;
            final SmileSection s = name.startsWith("svi")
                    ? new SviInterpolatedSmileSection(expiry, new Handle<>(forward), strikes, floating,
                            new Handle<>(atm), vols, none, none, 0.2, none, 0.05, false, false, true, false, true, true,
                            null, null, null)
                    : new NoArbSabrInterpolatedSmileSection(expiry, new Handle<>(forward), strikes, floating,
                            new Handle<>(atm), vols, 0.028, 0.55, 0.30, -0.10, true, true, true, true, true, null, null,
                            null);
            final Observer counter = () -> ++notified;
            s.addObserver(counter);
            notified = 0;
            forward.setValue(0.0305);
            comparison.same(name + ": before the first", notified, cpp.getInt("before_the_first"));
            forward.setValue(0.03);
            compare(name + ": first", s, cpp.getJSONObject("first"));
            forward.setValue(0.032);
            forward.setValue(0.031);
            compare(name + ": forward", s, cpp.getJSONObject("forward"));
            atm.setValue(0.19);
            compare(name + ": atm", s, cpp.getJSONObject("atm"));
            quotes.get(1).setValue(quotes.get(1).value() + 0.01);
            compare(name + ": volatility", s, cpp.getJSONObject("volatility"));
            quotes.get(0).invalidate();
            compare(name + ": without first", s, cpp.getJSONObject("without_first"));
            final Lazy lazy = lazy(s);
            lazy.freeze.run();
            forward.setValue(0.029);
            compare(name + ": frozen", s, cpp.getJSONObject("frozen"));
            lazy.unfreeze.run();
            compare(name + ": unfrozen", s, cpp.getJSONObject("unfrozen"));
            new Settings().setEvaluationDate(today.add(new Period(3, TimeUnit.Months)));
            compare(name + ": later", s, cpp.getJSONObject("later"));
            lazy.recalculate.run();
            compare(name + ": recalculated", s, cpp.getJSONObject("recalculated"));
            lazy.always.run();
            forward.setValue(0.0302);
            forward.setValue(0.0301);
            compare(name + ": always", s, cpp.getJSONObject("always"));
            lazy.firstOnly.run();
            forward.setValue(0.0302);
            forward.setValue(0.0301);
            compare(name + ": first only", s, cpp.getJSONObject("first_only"));
        }
        comparison.verify();
    }

    /** The two classes have no common base with these methods. */
    private record Lazy(Runnable freeze, Runnable unfreeze, Runnable recalculate, Runnable always,
            Runnable firstOnly) {
    }

    private static Lazy lazy(final SmileSection section) {
        if ( section instanceof SviInterpolatedSmileSection s )
            return new Lazy(s::freeze, s::unfreeze, s::recalculate, s::alwaysForwardNotifications,
                    s::forwardFirstNotificationOnly);
        final NoArbSabrInterpolatedSmileSection s = (NoArbSabrInterpolatedSmileSection) section;
        return new Lazy(s::freeze, s::unfreeze, s::recalculate, s::alwaysForwardNotifications,
                s::forwardFirstNotificationOnly);
    }

    private void compare(final String name, final SmileSection s, final JSONObject cpp) {
        final CppCase c = new CppCase(name, cpp, comparison);
        c.same("notified", notified);
        notified = 0;
        // a fit of C++ moves by up to 1e-10 when the forward changes by one ulp; the other model has nothing to fit
        final double tolerance = s instanceof SviInterpolatedSmileSection ? 1.1e-10 : 1.0e-12;
        c.tight("exercise_time", s::exerciseTime);
        c.tight("min_strike", s::minStrike);
        c.tight("max_strike", s::maxStrike);
        c.tight("atm_level", s::atmLevel);
        final double rmsError = s instanceof SviInterpolatedSmileSection svi ? svi.rmsError()
                : ((NoArbSabrInterpolatedSmileSection) s).rmsError();
        final double maxError = s instanceof SviInterpolatedSmileSection svi ? svi.maxError()
                : ((NoArbSabrInterpolatedSmileSection) s).maxError();
        comparison.relative(name + ": rms_error", rmsError, cpp.getDouble("rms_error"), Math.min(tolerance, 1.0e-12));
        // One ulp in a volatility quote moves C++ SVI max error by 1.44e-10 relative.
        final double maxErrorTolerance = s instanceof SviInterpolatedSmileSection ? 1.5e-10 : tolerance;
        comparison.relative(name + ": max_error", maxError, cpp.getDouble("max_error"), maxErrorTolerance);
        for ( int i = 0; i < STRIKES.length; ++i ) {
            comparison.relative(name + ": volatility at " + STRIKES[i], s.volatility(STRIKES[i]),
                    cpp.getJSONArray("volatility").getDouble(i), tolerance);
            comparison.relative(name + ": variance at " + STRIKES[i], s.variance(STRIKES[i]),
                    cpp.getJSONArray("variance").getDouble(i), tolerance);
        }
    }
}
