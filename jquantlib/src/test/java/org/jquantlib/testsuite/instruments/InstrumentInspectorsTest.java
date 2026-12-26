/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FractionalDividend;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.instruments.InflationCapFloor;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.YoYInflationCapFloor;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.model.shortrate.onefactormodels.Vasicek;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YoYInflationTermStructure;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * Small inspectors of instruments, models and indexes, and the critical price of Barone-Adesi and Whaley, against C++.
 * Reference: {@code migration-harness/cpp/probes/instruments/instrument_inspectors_probe.cpp}.
 */
public class InstrumentInspectorsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/instrument_inspectors");
    private static final Date TODAY = new Date(16, 9, 2015);

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    private static Object expected(final String name) {
        return REFERENCE.getCase(name).expectedRaw();
    }

    @Test
    public void fractionalDividend() {
        final JSONObject cpp = (JSONObject) expected("fractional dividend");
        final FractionalDividend dividend = new FractionalDividend(0.04, 250.0, TODAY);
        final FractionalDividend open = new FractionalDividend(0.04, TODAY);
        check.value("rate", cpp.get("rate"), dividend::rate);
        check.value("nominal", cpp.get("nominal"), dividend::nominal);
        check.value("amount", cpp.get("amount"), dividend::amount);
        check.value("rate only", cpp.get("rate only"), open::rate);
        check.same("no nominal", cpp.get("no nominal"), () -> open.nominal() == Constants.NULL_REAL);
        check.assertNoDifference();
    }

    @Test
    public void jointCalendar() {
        final JSONObject cpp = (JSONObject) expected("joint calendar");
        final Calendar calendar = new USDLibor(new Period(3, TimeUnit.Months)).jointCalendar();
        check.same("name", cpp.get("name"), calendar::name);
        final JSONArray holidays = new JSONArray();
        for (Date d = new Date(1, Month.January, 2016); d.le(new Date(31, Month.December, 2016)); d = d.add(1)) {
            if (!calendar.isWeekend(d.weekday()) && calendar.isHoliday(d)) {
                holidays.put(d.serialNumber());
            }
        }
        check.same("holidays", cpp.get("holidays").toString(), holidays::toString);
        check.assertNoDifference();
    }

    @Test
    public void impliedVolatilityOfAnInflationCap() {
        final InflationCapFloor cap = new YoYInflationCapFloor(InflationCapFloor.Type.Cap, new Leg(), List.of(0.03));
        final Handle<YoYInflationTermStructure> curve = new Handle<>();
        check.error("implied volatility", expected("implied volatility"), () -> cap.impliedVolatility(1.0, curve, 0.1));
        check.error("implied volatility, all arguments", expected("implied volatility"),
                () -> cap.impliedVolatility(1.0, curve, 0.1, 1.0e-4, 100, 1.0e-7, 4.0));
        check.assertNoDifference();
    }

    @Test
    public void pricingEngine() {
        final Instrument instrument = new Instrument() {
            @Override
            public boolean isExpired() {
                return false;
            }
        };
        final JSONObject none = (JSONObject) expected("no engine");
        check.same("null", none.get("null"), () -> instrument.pricingEngine() == null);
        check.error("npv without an engine", none.get("npv"), instrument::NPV);
        final PricingEngine engine =
                new GenericEngine<Instrument.Arguments, Instrument.Results>(null, new Instrument.ResultsImpl()) {
            @Override
            public void calculate() {
                throw new AssertionError("calculated without arguments");
            }
        };
        instrument.setPricingEngine(engine);
        final JSONObject cpp = (JSONObject) expected("no arguments");
        check.same("same", cpp.get("same"), () -> instrument.pricingEngine() == engine);
        check.error("npv without arguments", cpp.get("npv"), instrument::NPV);
        check.assertNoDifference();
    }

    @Test
    public void parametersOfModels() {
        final Vasicek vasicek = new Vasicek(0.03, 0.2, 0.04, 0.01, 0.15);
        check.values("vasicek", expected("vasicek"), () -> new double[] {vasicek.a(), vasicek.b(), vasicek.lambda(),
                vasicek.sigma(), vasicek.r0()});
        final Parameter parameter = new ConstantParameter(1.5, new BoundaryConstraint(1.0, 2.0));
        final Array inside = new Array(1).fill(1.25);
        final Array outside = new Array(1).fill(2.5);
        check.same("constraint", expected("constraint of a parameter").toString(),
                () -> new JSONArray(List.of(parameter.constraint().empty(), parameter.constraint().test(inside),
                        parameter.constraint().test(outside), new Parameter().constraint().empty(),
                        new Parameter().constraint().test(outside))).toString());
        check.same("size of an empty parameter", expected("size of an empty parameter"), new Parameter()::size);
        check.assertNoDifference();
    }

    @Test
    public void criticalPrice() {
        final JSONObject cpp = (JSONObject) expected("critical price");
        final PlainVanillaPayoff call = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final PlainVanillaPayoff put = new PlainVanillaPayoff(Option.Type.Put, 100.0);
        check.values("values", cpp.get("values"),
                () -> new double[] {BaroneAdesiWhaleyApproximationEngine.criticalPrice(call, 0.95, 0.9, 0.04),
                        BaroneAdesiWhaleyApproximationEngine.criticalPrice(put, 0.95, 0.9, 0.04),
                        BaroneAdesiWhaleyApproximationEngine.criticalPrice(put, 0.95, 0.9, 0.04, 1.0e-2),
                        BaroneAdesiWhaleyApproximationEngine.criticalPrice(call, 0.97, 0.99, 0.09, 1.0e-10)});
        check.error("negative rate", cpp.get("negative rate"),
                () -> BaroneAdesiWhaleyApproximationEngine.criticalPrice(put, 1.01, 0.9, 0.04));
        check.assertNoDifference();
    }
}
