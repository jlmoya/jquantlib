package org.jquantlib.testsuite.instruments;

import java.util.HashMap;
import java.util.Map;

import org.jquantlib.Settings;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.indexes.ibor.Aonia;
import org.jquantlib.indexes.ibor.Corra;
import org.jquantlib.indexes.ibor.Destr;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.indexes.ibor.FedFunds;
import org.jquantlib.indexes.ibor.Kofr;
import org.jquantlib.indexes.ibor.Nzocr;
import org.jquantlib.indexes.ibor.Saron;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.indexes.ibor.Sonia;
import org.jquantlib.indexes.ibor.Swestr;
import org.jquantlib.indexes.ibor.Tonar;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.junit.After;
import org.junit.Test;

/**
 * Start date that {@link MakeOIS} takes for each overnight index, by default and with one settlement day, against C++.
 * Reference: {@code migration-harness/cpp/probes/python/inst_oissettlement.cpp}.
 */
public class MakeOISReferenceTest {

    private final Date savedDate = new Settings().evaluationDate().clone();

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final Handle<YieldTermStructure> none = new Handle<YieldTermStructure>();
        final Map<String, OvernightIndex> indexes = new HashMap<>();
        indexes.put("Sonia", new Sonia(none));
        indexes.put("Corra", new Corra(none));
        indexes.put("Eonia", new Eonia(none));
        indexes.put("Estr", new Estr(none));
        indexes.put("FedFunds", new FedFunds(none));
        indexes.put("Sofr", new Sofr(none));
        indexes.put("Aonia", new Aonia(none));
        indexes.put("Tonar", new Tonar(none));
        indexes.put("Saron", new Saron(none));
        indexes.put("Nzocr", new Nzocr(none));
        indexes.put("Destr", new Destr(none));
        indexes.put("Swestr", new Swestr(none));
        indexes.put("Kofr", new Kofr(none));
        // a copy is a plain overnight index and no longer known as Corra
        indexes.put("cloned Corra", (OvernightIndex) new Corra(none).clone(none).currentLink());

        final ReferenceReader reference = ReferenceReader.load("python/inst_oissettlement");
        final Date today = new Date(((Number) reference.getCase("today").expectedRaw()).intValue());
        new Settings().setEvaluationDate(today);
        final Period tenor = new Period(6, TimeUnit.Months);
        final ReferenceCheck check = new ReferenceCheck();
        for (final String name : reference.caseNames()) {
            if (name.equals("today")) {
                continue;
            }
            final JSONArray cpp = (JSONArray) reference.getCase(name).expectedRaw();
            final OvernightIndex index = indexes.get(name);
            check.date(name + " by default", cpp.get(0),
                    () -> new MakeOIS(tenor, index, 0.01).value().startDate());
            check.date(name + " with one settlement day", cpp.get(1),
                    () -> new MakeOIS(tenor, index, 0.01).withSettlementDays(1).value().startDate());
        }
        check.assertNoDifference();
    }
}
