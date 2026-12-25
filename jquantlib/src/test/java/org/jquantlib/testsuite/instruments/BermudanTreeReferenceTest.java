/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.lattices.Lattice;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.OneFactorModel;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.pricingengines.swap.DiscretizedSwap;
import org.jquantlib.pricingengines.swap.TreeVanillaSwapEngine;
import org.jquantlib.pricingengines.swaption.DiscretizedSwaption;
import org.jquantlib.pricingengines.swaption.TreeSwaptionEngine;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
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
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Bermudan swaption in a Hull-White tree against C++, from the coupon times over the tree to the price. Reference:
 * {@code migration-harness/cpp/probes/instruments/bermudan_tree_state_probe.cpp}.
 */
public class BermudanTreeReferenceTest {

    private static final int TIME_STEPS = 50;

    private final JSONObject cpp = (JSONObject) ReferenceReader.load("instruments/bermudan_tree_state")
            .getCase("scan").expectedRaw();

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

    private static void check(final String what, final double java, final double cpp) {
        assertTrue(what + ": " + java + ", C++ " + cpp, Tolerance.tight(java, cpp));
    }

    private void checkTimes(final String leg, final Leg coupons) {
        final JSONArray resets = cpp.getJSONArray(leg + "_reset_times");
        final JSONArray payments = cpp.getJSONArray(leg + "_pay_times");
        assertEquals(leg, resets.length(), coupons.size());
        for (int i = 0; i < coupons.size(); i++) {
            final Coupon coupon = (Coupon) coupons.get(i);
            check(leg + " reset " + i, dc.yearFraction(today, coupon.accrualStartDate()), resets.getDouble(i));
            check(leg + " payment " + i, dc.yearFraction(today, coupon.date()), payments.getDouble(i));
        }
    }

    @Test
    public void couponTimes() {
        check("atm rate", atmSwap.fixedRate(), cpp.getDouble("atm_rate"));
        checkTimes("fixed", atmSwap.fixedLeg());
        checkTimes("floating", atmSwap.floatingLeg());
    }

    @Test
    public void tree() {
        final Swaption.ArgumentsImpl args = new Swaption.ArgumentsImpl();
        args.swap = atmSwap;
        args.exercise = new BermudanExercise(new Date[] { exerciseDates.get(0) });
        final List<Double> mandatory = new DiscretizedSwaption(args, today, dc).mandatoryTimes();
        final JSONArray cppMandatory = cpp.getJSONArray("mandatory_times_n1");
        assertEquals(cppMandatory.length(), mandatory.size());
        for (int i = 0; i < mandatory.size(); i++) {
            check("mandatory time " + i, mandatory.get(i), cppMandatory.getDouble(i));
        }

        final TimeGrid grid = new TimeGrid(mandatory, TIME_STEPS);
        final JSONArray cppGrid = cpp.getJSONArray("grid_times_n1");
        assertEquals(cpp.getInt("grid_size_n1"), grid.size());
        for (int i = 0; i < grid.size(); i++) {
            check("grid time " + i, grid.at(i), cppGrid.getDouble(i));
        }

        final Lattice lattice = model.tree(grid);
        final OneFactorModel.ShortRateTree tree = (OneFactorModel.ShortRateTree) lattice;
        final JSONArray sizes = cpp.getJSONArray("tree_sizes");
        for (int i = 0; i < sizes.length(); i++) {
            assertEquals("tree size " + i, sizes.getInt(i), tree.size(i));
            final JSONArray x = cpp.getJSONArray("tree_x").getJSONArray(i);
            final JSONArray discounts = cpp.getJSONArray("tree_disc").getJSONArray(i);
            for (int j = 0; j < x.length(); j++) {
                check("x " + i + " " + j, tree.underlying(i, j), x.getDouble(j));
                check("discount " + i + " " + j, tree.discount(i, j), discounts.getDouble(j));
            }
        }

        final VanillaSwap.ArgumentsImpl swapArgs = new VanillaSwap.ArgumentsImpl();
        atmSwap.setupArguments(swapArgs);
        final DiscretizedSwap swap = new DiscretizedSwap(swapArgs, today, dc);
        swap.initialize(lattice, cpp.getDouble("last_payment"));
        swap.rollback(cpp.getDouble("exercise_time"));
        swap.preAdjustValues();
        final Array values = swap.values();
        final JSONArray cppValues = cpp.getJSONArray("underlying_values_at_exTime");
        assertEquals(cppValues.length(), values.size());
        for (int i = 0; i < values.size(); i++) {
            // for a nominal of 1: the values are differences of legs of that size, and one of them is almost 0
            check("swap value " + i, values.get(i) / 1000.0, cppValues.getDouble(i) / 1000.0);
        }
    }

    @Test
    public void swapPrice() {
        final VanillaSwap receiver = new VanillaSwap(VanillaSwap.Type.Receiver, 1000.0, atmSwap.fixedSchedule(), 0.04,
                atmSwap.fixedDayCount(), atmSwap.floatingSchedule(), atmSwap.iborIndex(), 0.001,
                atmSwap.floatingDayCount());
        receiver.setPricingEngine(new TreeVanillaSwapEngine(model, TIME_STEPS, ts));
        check("swap", receiver.NPV(), cpp.getDouble("tree_swap_npv"));
    }

    @Test
    public void prices() {
        final TreeSwaptionEngine engine = new TreeSwaptionEngine(model, TIME_STEPS, ts);
        for (int n = 1; n <= exerciseDates.size(); n++) {
            final Swaption swaption = new Swaption(atmSwap,
                    new BermudanExercise(exerciseDates.subList(0, n).toArray(new Date[0])));
            swaption.setPricingEngine(engine);
            check(n + " exercises", swaption.NPV(), cpp.getDouble("tree_npv_" + n + "ex"));
        }
    }
}
