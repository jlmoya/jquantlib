package org.jquantlib.testsuite.helpers;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.helpers.FDAmericanDividendOptionHelper;
import org.jquantlib.helpers.FDEuropeanDividendOptionHelper;
import org.jquantlib.instruments.Option;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

public class FDDividendOptionTest implements Runnable {

    public static void main(final String[] args) {
        new FDDividendOptionTest().run();
    }

    final private Calendar calendar;
    final private Date today;
    final private Date settlementDate;
    final private Option.Type type;
    final private double strike;
    final private double underlying;
    final private /*@Rate*/ double riskFreeRate;
    final private /*@Volatility*/ double volatility;
    final private double dividendYield;
    final private Date maturityDate;
    final private DayCounter dc;
    final private List<Date> divDates;
    final private List<Double> divAmounts;

    private final boolean quiet = false;

    public FDDividendOptionTest() {
        this.calendar = new Target();
        this.today = new Date(15, Month.May, 1998);
        this.settlementDate = new Date(17, Month.May, 1998);

        this.type = Option.Type.Put;
        this.strike = 40.0;
        this.underlying = 36.0;
        this.riskFreeRate = 0.06;
        this.volatility = 0.2;
        this.dividendYield = 0.00;

        this.maturityDate = new Date(17, Month.May, 1999);
        this.dc = new Actual365Fixed();

        this.divDates = new ArrayList<Date>();
        this.divAmounts = new ArrayList<Double>();
        for (int i=1; i<=3; i++) {
            final Date divDate = today.add(new Period(i*3, TimeUnit.Months)).add(new Period(15, TimeUnit.Days));
            divDates.add(divDate);
            divAmounts.add(2.06);
        }
    }

    // QuantLib v1.44.1 Crank-Nicolson rollback (finitedifferencemodel.hpp:79-87)
    // with 100 points and 100 steps per interval. The legacy price and payoff
    // grids share the first dividend rescaling before the payoff is regridded.
    // Implied vol uses VanillaOption (vanillaoption.cpp:49-91) at 110% of NPV.
    private static void check(final String field, final double expected, final double actual) {
        assertEquals(field, expected, actual, Math.max(1.0e-14, 1.0e-12 * Math.abs(expected)));
    }

    public void run() {
        testEuropeanFDDividendOption();
        testAmericanFDDividendOption();
    }

    @Test
    public void testEuropeanFDDividendOption() {
        if (!quiet) {
            QL.info("::::: " + this.getClass().getSimpleName() + " ::::: European Dividend Option :::::");
        }

        new Settings().setEvaluationDate(today);

        final FDEuropeanDividendOptionHelper option = new FDEuropeanDividendOptionHelper(
                type, underlying, strike, riskFreeRate, dividendYield, volatility,
                settlementDate, maturityDate,
                divDates, divAmounts,
                calendar, dc);

        final double value  = option.NPV();
        final double delta  = option.delta();
        final double gamma  = option.gamma();
        final double theta  = option.theta();
        final double vega   = option.vega();
        final double rho    = option.rho();

        check("NPV", 8.084115674976765, value);
        check("delta", -0.6649699798141108, delta);
        check("gamma", 0.023780048621289365, gamma);
        assertEquals("theta", 0.0, theta, 0.0);
        // Raising spot by one ulp in C++ moves the central differences by
        // 1.46e-9 (vega) and 3.99e-9 (rho) for this European put.
        assertEquals("vega", 7.129247696591178, vega, 1.46e-9);
        assertEquals("rho", -36.29319941704049, rho, 3.99e-9);

        // market price: simply guess something 10% higher than theoretical
        final double ivol = option.impliedVolatility(value*1.10);

        check("implied volatility", 0.29393883725734404, ivol);

        if (!quiet) {
            QL.info(String.format("value       = %13.9f", value));
            QL.info(String.format("delta       = %13.9f", delta));
            QL.info(String.format("gamma       = %13.9f", gamma));
            QL.info(String.format("theta       = %13.9f", theta));
            QL.info(String.format("vega        = %13.9f", vega));
            QL.info(String.format("rho         = %13.9f", rho));
            //
            QL.info(String.format("implied vol = %13.9f", ivol));
        }
    }

    @Test
    public void testAmericanFDDividendOption() {
        if (!quiet) {
            QL.info("::::: " + this.getClass().getSimpleName() + " ::::: American Dividend Option :::::");
        }

        new Settings().setEvaluationDate(today);

        final FDAmericanDividendOptionHelper option = new FDAmericanDividendOptionHelper(
                type, underlying, strike, riskFreeRate, dividendYield, volatility,
                settlementDate, maturityDate,
                divDates, divAmounts,
                calendar, dc);

        final double value = option.NPV();
        final double delta = option.delta();
        final double gamma = option.gamma();
        final double theta = option.theta();
        final double vega  = option.vega();
        final double rho   = option.rho();

        check("NPV", 8.459969009854959, value);
        check("delta", -0.6835669939472446, delta);
        check("gamma", 0.02217725055735776, gamma);
        assertEquals("theta", 0.0, theta, 0.0);
        // Raising spot by one ulp in C++ moves the central differences by
        // 1.42e-9 (vega) and 3.40e-9 (rho) for this American put.
        assertEquals("vega", 6.169119243049081, vega, 1.42e-9);
        assertEquals("rho", -30.70478880025836, rho, 3.40e-9);

        // market price: simply guess something 10% higher than theoretical
        final double ivol = option.impliedVolatility(value*1.10);

        check("implied volatility", 0.27515955674606135, ivol);

        if (!quiet) {
            QL.info(String.format("value       = %13.9f", value));
            QL.info(String.format("delta       = %13.9f", delta));
            QL.info(String.format("gamma       = %13.9f", gamma));
            QL.info(String.format("theta       = %13.9f", theta));
            QL.info(String.format("vega        = %13.9f", vega));
            QL.info(String.format("rho         = %13.9f", rho));
            //
            QL.info(String.format("implied vol = %13.9f", ivol));
        }
    }

}
