/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorModel;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swap.DiscretizedSwap;
import org.jquantlib.pricingengines.swaption.DiscretizedSwaption;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class BermudanRollbackProbeTest {

    private final Date today = new Date(15, Month.February, 2002);
    private final DayCounter dc = new Actual365Fixed();

    private final RelinkableHandle<YieldTermStructure> ts = new RelinkableHandle<YieldTermStructure>();

    private Date savedDate;
    private VanillaSwap atmSwap;
    private List<Date> exerciseDates;
    private HullWhite model;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(today);

        final Date settle = new Date(19, Month.February, 2002);
        final IborIndex index = new Euribor6M(ts);
        final Calendar cal = index.fixingCalendar();
        ts.linkTo(new FlatForward(settle, 0.04875825, dc));

        final Date start = cal.advance(settle, new Period(1, TimeUnit.Years));
        final Date maturity = cal.advance(start, new Period(5, TimeUnit.Years));
        final Schedule fixed = new Schedule(start, maturity, new Period(Frequency.Annual), cal,
                BusinessDayConvention.Unadjusted, BusinessDayConvention.Unadjusted,
                DateGeneration.Rule.Forward, false);
        final Schedule floating = new Schedule(start, maturity, new Period(Frequency.Semiannual), cal,
                BusinessDayConvention.ModifiedFollowing, BusinessDayConvention.ModifiedFollowing,
                DateGeneration.Rule.Forward, false);
        final DayCounter fixedDc = new Thirty360(Thirty360.Convention.BondBasis);

        final VanillaSwap swap = new VanillaSwap(VanillaSwap.Type.Payer, 1000.0, fixed, 0.0, fixedDc, floating,
                index, 0.0, index.dayCounter());
        swap.setPricingEngine(new DiscountingSwapEngine(ts));
        atmSwap = new VanillaSwap(VanillaSwap.Type.Payer, 1000.0, fixed, swap.fairRate(), fixedDc, floating,
                index, 0.0, index.dayCounter());
        atmSwap.setPricingEngine(new DiscountingSwapEngine(ts));

        exerciseDates = new ArrayList<>();
        for (final CashFlow cf : atmSwap.fixedLeg()) {
            exerciseDates.add(((Coupon) cf).accrualStartDate());
        }
        model = new HullWhite(ts, 0.048696, 0.0058904);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void exerciseSubsets() {
        final JSONObject cpp = (JSONObject) ReferenceReader.load("instruments/bermudan_tree_diag")
                .getCase("scan").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        final TreeSwaptionEngine engine = new TreeSwaptionEngine(model, 50, ts);
        assertEquals(cpp.length(), exerciseDates.size());
        for (int n = 1; n <= exerciseDates.size(); ++n) {
            final Swaption swaption = new Swaption(atmSwap,
                    new BermudanExercise(exerciseDates.subList(0, n).toArray(new Date[0])));
            swaption.setPricingEngine(engine);
            check.value("exercises " + n, cpp.get("berm_" + n + "ex"), swaption::NPV);
        }
        check.assertNoDifference();
    }

    private static void vector(final ReferenceCheck check, final JSONObject row, final String key, final Array values) {
        check.values(key, row.get(key), () -> IntStream.range(0, values.size()).mapToDouble(values::get).toArray());
    }

    @Test
    public void firstExercise() {
        final JSONObject cpp = (JSONObject) ReferenceReader.load("instruments/bermudan_engine_path")
                .getCase("scan").expectedRaw();
        final ReferenceCheck check = new ReferenceCheck();
        final Swaption option = new Swaption(atmSwap, new BermudanExercise(new Date[]{exerciseDates.get(0)}));
        option.setPricingEngine(new TreeSwaptionEngine(model, 50, ts));
        check.value("ATM", cpp.get("atm_rate"), atmSwap::fixedRate);
        check.value("engine", cpp.get("engine_npv_n1"), option::NPV);

        // The probe also builds the lattice from today, distinct from the engine's curve reference date.
        final Swaption.ArgumentsImpl args = new Swaption.ArgumentsImpl();
        option.setupArguments(args);
        final DiscretizedSwaption exercise = new DiscretizedSwaption(args, today, dc);
        final TimeGrid grid = new TimeGrid(exercise.mandatoryTimes(), 50);
        final OneFactorModel.ShortRateTree tree = (OneFactorModel.ShortRateTree) model.tree(grid);
        final double t = dc.yearFraction(today, exerciseDates.get(0));
        check.value("exercise", cpp.get("exercise_time"), () -> t);
        check.same("step", cpp.get("grid_index_at_exTime"), () -> grid.index(t));
        vector(check, cpp, "state_prices_at_exTime", tree.statePrices(grid.index(t)));

        final VanillaSwap.ArgumentsImpl underlying = new VanillaSwap.ArgumentsImpl();
        atmSwap.setupArguments(underlying);
        final double last = dc.yearFraction(today, atmSwap.maturityDate());
        final DiscretizedSwap swap = new DiscretizedSwap(underlying, today, dc);
        swap.initialize(tree, last);
        swap.partialRollback(t);
        vector(check, cpp, "und_after_partialRollback", swap.values());
        swap.preAdjustValues();
        vector(check, cpp, "und_after_preAdjust", swap.values());
        final DiscretizedSwap direct = new DiscretizedSwap(underlying, today, dc);
        direct.initialize(tree, last);
        direct.rollback(t);
        direct.preAdjustValues();
        vector(check, cpp, "und_direct_after_rollback_preAdjust", direct.values());

        for (final Object item : cpp.getJSONArray("snapshots")) {
            final JSONObject row = (JSONObject) item;
            switch (row.getString("step")) {
                case "after_initialize" -> exercise.initialize(tree, t);
                case "after_rollback" -> exercise.rollback(t);
                default -> throw new AssertionError(row);
            }
            check.value(row.getString("step"), row.get("time"), exercise::time);
            vector(check, row, "swaption_values", exercise.values());
        }
        check.value("present value", cpp.get("present_value"), exercise::presentValue);
        check.value("time", cpp.get("swaption_time_at_pv"), exercise::time);
        check.assertNoDifference();
    }
}
