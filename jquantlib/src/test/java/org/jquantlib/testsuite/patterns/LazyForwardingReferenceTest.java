/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.patterns;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.CompositeInstrument;
import org.jquantlib.instruments.FloatFloatSwap;
import org.jquantlib.instruments.FloatFloatSwaption;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.NonstandardSwap;
import org.jquantlib.instruments.NonstandardSwaption;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Stock;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.swaption.BachelierSwaptionEngine;
import org.jquantlib.pricingengines.swaption.BlackSwaptionEngine;
import org.jquantlib.pricingengines.swaption.G2SwaptionEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Which notifications a lazy object passes on: by default, in each of its states, and for the objects that an
 * instrument holds. Reference: {@code migration-harness/cpp/probes/patterns/lazy_forwarding_probe.cpp}.
 */
public class LazyForwardingReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("patterns/lazy_forwarding");
    private static final Period FIVE_YEARS = new Period(5, TimeUnit.Years);
    private static final Period ONE_YEAR = new Period(1, TimeUnit.Years);

    private Handle<YieldTermStructure> curve;
    private IborIndex euribor;
    private double value = 1.0;

    private static class Counter implements Observer {
        private int count;

        @Override
        public void update() {
            count++;
        }

        private int take() {
            final int n = count;
            count = 0;
            return n;
        }
    }

    @Before
    public void curve() {
        final Date today = new Date(16, Month.September, 2015);
        new Settings().setEvaluationDate(today);
        curve = new Handle<YieldTermStructure>(new FlatForward(today.clone(), 0.03, new Actual365Fixed()));
        euribor = new Euribor6M(curve);
    }

    private VanillaSwap vanilla() {
        return new MakeVanillaSwap(FIVE_YEARS, euribor, 0.03, ONE_YEAR).value();
    }

    private OvernightIndexedSwap overnight() {
        return new MakeOIS(FIVE_YEARS, new Sofr(curve), 0.03, ONE_YEAR).value();
    }

    private FloatFloatSwap floatFloat() {
        final Schedule schedule = vanilla().floatingSchedule();
        final double none = Constants.NULL_REAL;
        return new FloatFloatSwap(VanillaSwap.Type.Payer, 1.0, 1.0, schedule, euribor, new Actual360(), schedule,
                euribor, new Actual360(), false, false, 1.0, 0.0, none, none, 1.0, 0.0, none, none);
    }

    private static EuropeanExercise exercise() {
        return new EuropeanExercise(new Date(16, Month.September, 2016));
    }

    /** What an observer sees of two updates without a calculation, compared with C++. */
    private static void check(final String name, final LazyObject held) {
        final Counter counter = new Counter();
        held.addObserver(counter);
        final JSONArray seen = new JSONArray();
        for (int i = 0; i < 2; i++) {
            held.update();
            seen.put(counter.take());
        }
        assertEquals(name, REFERENCE.getCase(name).expectedArray().toString(), seen.toString());
    }

    @Test
    public void byDefault() {
        assertEquals(REFERENCE.getCase("default").expectedRaw(),
                LazyObject.Defaults.instance().forwardsAllNotifications());
    }

    @Test
    public void stockInEachState() {
        final SimpleQuote quote = new SimpleQuote(value);
        final Stock stock = new Stock(new Handle<Quote>(quote));
        final Counter counter = new Counter();
        stock.addObserver(counter);
        final JSONObject seen = new JSONObject();
        final java.util.function.Consumer<String> change = name -> {
            quote.setValue(value += 1.0);
            seen.put(name, counter.take());
        };
        change.accept("never calculated");
        stock.NPV();
        change.accept("calculated");
        change.accept("not calculated since");
        stock.NPV();
        change.accept("calculated again");
        quote.reset();
        counter.take();
        assertThrows(LibraryException.class, stock::NPV);
        change.accept("calculation failed");
        change.accept("after the failed one");
        stock.NPV();
        stock.freeze();
        change.accept("frozen");
        stock.unfreeze();
        seen.put("unfreeze", counter.take());
        change.accept("after unfreeze");
        final JSONObject expected = (JSONObject) REFERENCE.getCase("stock").expectedRaw();
        assertTrue(expected + " but was " + seen, expected.similar(seen));
    }

    @Test
    public void swapsOnTheirOwn() {
        check("swap", vanilla());
        check("overnight swap", overnight());
        check("nonstandard swap", new NonstandardSwap(vanilla()));
        check("float-float swap", floatFloat());
    }

    @Test
    public void swapOfASwaption() {
        final VanillaSwap swap = vanilla();
        final Swaption swaption = new Swaption(swap, exercise());
        check("swap of a swaption", swap);
        check("swap of a nonstandard swaption made from a swaption",
                new NonstandardSwaption(swaption).underlyingSwap());
    }

    @Test
    public void overnightSwapOfASwaption() {
        final OvernightIndexedSwap swap = overnight();
        new Swaption(swap, exercise());
        check("overnight swap of a swaption", swap);
    }

    @Test
    public void exoticSwapOfASwaption() {
        final NonstandardSwap nonstandard = new NonstandardSwap(vanilla());
        new NonstandardSwaption(nonstandard, exercise());
        check("nonstandard swap of a swaption", nonstandard);
        final FloatFloatSwap floatFloat = floatFloat();
        new FloatFloatSwaption(floatFloat, exercise());
        check("float-float swap of a swaption", floatFloat);
    }

    @Test
    public void instrumentsOfAComposite() {
        final CompositeInstrument composite = new CompositeInstrument();
        final VanillaSwap added = vanilla();
        composite.add(added);
        check("swap added to a composite", added);
        final VanillaSwap subtracted = vanilla();
        composite.subtract(subtracted);
        check("swap subtracted from a composite", subtracted);
    }

    /** An engine that prices the swap of the swaption while it calculates. */
    private void checkAfterPrice(final String engineName, final PricingEngine engine) {
        final Swaption swaption = new Swaption(vanilla(), exercise());
        swaption.setPricingEngine(engine);
        final Counter counter = new Counter();
        swaption.addObserver(counter);
        final JSONArray seen = new JSONArray();
        for (int i = 0; i < 2; i++) {
            swaption.NPV();
            seen.put(new JSONObject().put("calculated", swaption.isCalculated()).put("updates", counter.take()));
        }
        final JSONArray expected =
                REFERENCE.getCase("swaption after its price, " + engineName + " engine").expectedArray();
        assertTrue(expected + " but was " + seen, expected.similar(seen));
    }

    @Test
    public void swaptionAfterItsPriceWithBlack() {
        checkAfterPrice("Black", new BlackSwaptionEngine(curve, 0.2));
    }

    @Test
    public void swaptionAfterItsPriceWithBachelier() {
        checkAfterPrice("Bachelier", new BachelierSwaptionEngine(curve, 0.01));
    }

    @Test
    public void swaptionAfterItsPriceWithG2() {
        checkAfterPrice("G2", new G2SwaptionEngine(new G2(curve), 6.0, 16));
    }
}
