/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.testsuite.currency;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.jquantlib.Settings;
import org.jquantlib.currencies.America.CADCurrency;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.currencies.Asia.HKDCurrency;
import org.jquantlib.currencies.Asia.JPYCurrency;
import org.jquantlib.currencies.Currency;
import org.jquantlib.currencies.Europe.CHFCurrency;
import org.jquantlib.currencies.Europe.DKKCurrency;
import org.jquantlib.currencies.Europe.NOKCurrency;
import org.jquantlib.currencies.Europe.SEKCurrency;
import org.jquantlib.currencies.ExchangeRate;
import org.jquantlib.currencies.ExchangeRateManager;
import org.jquantlib.currencies.Europe.ATSCurrency;
import org.jquantlib.currencies.Europe.DEMCurrency;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.currencies.Money;
import org.jquantlib.currencies.Oceania.AUDCurrency;
import org.jquantlib.math.Rounding;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.Set;

/**
 * Cross-validation of {@link ExchangeRateManager} against QuantLib C++ v1.42.1.
 * Reference values come from
 * {@code migration-harness/cpp/probes/currencies/exchangerate_manager_probe.cpp}.
 */
public class ExchangeRateManagerTest {

    private static final ReferenceReader REF =
            ReferenceReader.load("currencies/exchangerate_manager");

    private ExchangeRateManager erm;

    @Before
    public void setUp() {
        // clear() re-populates addKnownRates so each test starts from the
        // C++-equivalent default state.
        erm = ExchangeRateManager.getInstance();
        erm.clear();
    }

    @Test
    public void knownRateEurAts() {
        final ExchangeRate r = erm.lookup(new EURCurrency(), new ATSCurrency(),
                new Date(1, Month.January, 2002), ExchangeRate.Type.Direct);
        assertTrue("EUR/ATS fixed known rate must match C++ v1.42.1 exactly",
                Tolerance.exact(r.rate(),
                        REF.getCase("knownRateEurAts").expectedDouble()));
    }

    @Test
    public void customAddedUsdEur() {
        erm.add(new ExchangeRate(new USDCurrency(), new EURCurrency(), 0.92),
                new Date(1, Month.January, 2020),
                new Date(31, Month.December, 2020));
        final ExchangeRate r = erm.lookup(new USDCurrency(), new EURCurrency(),
                new Date(15, Month.June, 2020), ExchangeRate.Type.Direct);
        assertTrue("Custom-added USD/EUR rate must be returned by lookup",
                Tolerance.exact(r.rate(),
                        REF.getCase("customAddedUsdEur").expectedDouble()));
    }

    @Test
    public void multipleEntries2019() {
        // Add two non-overlapping GBP/JPY entries; look up date in 2019 range.
        // Historically a Java regression (fetch bug returning null when the
        // matching index equals rates.size()-1) — this test guards against it.
        erm.add(new ExchangeRate(new GBPCurrency(), new JPYCurrency(), 150.0),
                new Date(1, Month.January, 2020),
                new Date(31, Month.December, 2020));
        erm.add(new ExchangeRate(new GBPCurrency(), new JPYCurrency(), 140.0),
                new Date(1, Month.January, 2019),
                new Date(31, Month.December, 2019));
        final ExchangeRate r = erm.lookup(new GBPCurrency(), new JPYCurrency(),
                new Date(1, Month.July, 2019), ExchangeRate.Type.Direct);
        assertTrue("GBP/JPY date-range lookup must find the 2019 entry",
                Tolerance.exact(r.rate(),
                        REF.getCase("multipleEntries2019").expectedDouble()));
    }

    @Test
    public void multipleEntries2020() {
        erm.add(new ExchangeRate(new GBPCurrency(), new JPYCurrency(), 150.0),
                new Date(1, Month.January, 2020),
                new Date(31, Month.December, 2020));
        erm.add(new ExchangeRate(new GBPCurrency(), new JPYCurrency(), 140.0),
                new Date(1, Month.January, 2019),
                new Date(31, Month.December, 2019));
        final ExchangeRate r = erm.lookup(new GBPCurrency(), new JPYCurrency(),
                new Date(1, Month.July, 2020), ExchangeRate.Type.Direct);
        assertTrue("GBP/JPY date-range lookup must find the 2020 entry",
                Tolerance.exact(r.rate(),
                        REF.getCase("multipleEntries2020").expectedDouble()));
    }

    @Test
    public void knownRateEurDemAfterClear() {
        // clear() should also re-populate the known rates (matches C++ behavior).
        erm.clear();
        final ExchangeRate r = erm.lookup(new EURCurrency(), new DEMCurrency(),
                new Date(1, Month.January, 2001), ExchangeRate.Type.Direct);
        assertTrue("EUR/DEM still available after clear() because clear() re-populates",
                Tolerance.exact(r.rate(),
                        REF.getCase("knownRateEurDemAfterClear").expectedDouble()));
    }

    @Test
    public void directLookupThrowsWhenNotFound() {
        // Lookup a pair we haven't added. C++ throws QL_FAIL; Java throws
        // LibraryException. Both are Error/RuntimeException — assert that
        // some unchecked exception is thrown.
        try {
            erm.lookup(new USDCurrency(), new JPYCurrency(),
                    new Date(1, Month.January, 2010), ExchangeRate.Type.Direct);
            fail("expected exception for missing USD/JPY direct lookup");
        } catch (final RuntimeException expected) {
            // LibraryException is a RuntimeException subclass — catch the parent.
            // pass
        }
    }

    @Test
    public void severalWays() {
        final Currency usd = new USDCurrency();
        final Currency chf = new CHFCurrency();
        final Currency[] between = {new GBPCurrency(), new SEKCurrency(), new JPYCurrency(), new CADCurrency(),
                new AUDCurrency(), new DKKCurrency(), new NOKCurrency(), new HKDCurrency()};
        final JSONArray cpp = REF.getCase("severalWays").expectedArray();
        final ReferenceCheck check = new ReferenceCheck();
        for (int n = between.length; n > 0; n--) {
            erm.clear();
            for (int i = 0; i < n; i++) {
                erm.add(new ExchangeRate(usd, between[i], 1.0 + i));
                erm.add(new ExchangeRate(between[i], chf, 2.0 + i));
            }
            check.values(n + " ways", cpp.get(between.length - n),
                    () -> new double[] {erm.lookup(usd, chf).rate(), erm.lookup(chf, usd).rate()});
        }
        check.assertNoDifference();
    }

    @Test
    public void refused() {
        final JSONObject cpp = (JSONObject) REF.getCase("refused").expectedRaw();
        final Currency usd = new USDCurrency();
        final Currency chf = new CHFCurrency();
        final Currency gbp = new GBPCurrency();
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        final ExchangeRate rate = new ExchangeRate(usd, chf, 1.5);
        erm.add(rate, today, today);
        final ReferenceCheck check = new ReferenceCheck();
        check.value("no date", cpp.get("no date"), () -> erm.lookup(usd, chf).rate());
        check.value("no date, direct", cpp.get("no date, direct"),
                () -> erm.lookup(usd, chf, new Date(), ExchangeRate.Type.Direct).rate());
        check.error("direct", cpp.get("direct"),
                () -> erm.lookup(usd, gbp, new Date(), ExchangeRate.Type.Direct));
        check.error("derived", cpp.get("derived"), () -> erm.lookup(usd, gbp));
        check.error("the day after", cpp.get("the day after"), () -> erm.lookup(usd, chf, today.add(1)));
        check.error("computer's date", cpp.get("computer's date") + "or " + Date.todaysDate(),
                () -> erm.lookup(usd, chf, Date.todaysDate()));
        check.error("exchange", cpp.get("exchange"), () -> rate.exchange(new Money(1.0, gbp)));
        check.error("chain", cpp.get("chain"),
                () -> ExchangeRate.chain(rate, new ExchangeRate(gbp, new SEKCurrency(), 1.5)));
        check.assertNoDifference();
    }

    @Test
    public void minorUnits() {
        final JSONObject cpp = (JSONObject) REF.getCase("minorUnits").expectedRaw();
        final Currency own = new Currency("Own", "OWN", 999, "o", "p", 100, new Rounding(), new USDCurrency(),
                Set.of("OWp", "OWX"));
        final ReferenceCheck check = new ReferenceCheck();
        check.same("own", cpp.get("own").toString(), () -> new JSONArray(own.minorUnitCodes()).toString());
        check.same("triangulated", cpp.get("triangulated"), () -> own.triangulationCurrency().code());
        check.same("pound", cpp.get("pound").toString(),
                () -> new JSONArray(new GBPCurrency().minorUnitCodes()).toString());
        check.error("none", cpp.get("none"), () -> new Currency().minorUnitCodes());
        check.assertNoDifference();
    }

}
