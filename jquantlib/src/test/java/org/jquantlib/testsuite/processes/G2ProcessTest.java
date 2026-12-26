/*
 Copyright (C) 2026 Jose Moya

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

package org.jquantlib.testsuite.processes;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.QL;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.PseudoRandom;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.methods.montecarlo.MultiPath;
import org.jquantlib.methods.montecarlo.MultiPathGenerator;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.model.shortrate.twofactormodels.TwoFactorModel;
import org.jquantlib.processes.G2ForwardProcess;
import org.jquantlib.processes.G2Process;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.TimeGrid;
import org.jquantlib.time.calendars.Target;
import org.junit.Test;

/**
 * Port of C++ {@code test-suite/g2process.cpp}, with the tolerances of the C++ tests.
 */
public class G2ProcessTest {

    /** The deterministic offset phi(t) of the G2++ model, from {@code G2::FittingParameter::Impl::value}. */
    private static double referencePhi(final Handle<YieldTermStructure> h, final double t, final double a,
            final double sigma, final double b, final double eta, final double rho) {
        final double forward = h.currentLink().forwardRate(t, t, Compounding.Continuous, Frequency.NoFrequency).rate();
        final double temp1 = sigma * (1.0 - Math.exp(-a * t)) / a;
        final double temp2 = eta * (1.0 - Math.exp(-b * t)) / b;
        return 0.5 * temp1 * temp1 + 0.5 * temp2 * temp2 + rho * temp1 * temp2 + forward;
    }

    private static Handle<YieldTermStructure> makeFlatCurve(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(0, new Target(), rate, new Actual365Fixed()));
    }

    @Test
    public void testG2ProcessDriftIncludesTermStructure() {
        QL.info("Testing that G2Process drift includes the term-structure shift...");

        final double a = 0.1, sigma = 0.01, b = 0.2, eta = 0.013, rho = -0.5;
        final G2Process paramOnly = new G2Process(a, sigma, b, eta, rho);
        final G2Process withCurve = new G2Process(a, sigma, b, eta, rho, makeFlatCurve(0.04));

        final double t = 1.5;
        final Array z = new Array(new double[] { 0.002, -0.003 });
        final Array d1 = paramOnly.drift(t, z);
        final Array d2 = withCurve.drift(t, z);

        assertTight("y-drift should not depend on the term structure", d1.get(1), d2.get(1), 1e-12);

        // the x-component differs by a*phi(t) + phi'(t), with the numerical derivative of the implementation
        final double h = 1.0e-4;
        final double phiT = withCurve.phi(t);
        final double phiTh = withCurve.phi(t + h);
        assertTight("x-drift shift", a * phiT + (phiTh - phiT) / h, d2.get(0) - d1.get(0), 1e-10);

        // the diffusion is deterministic and does not depend on the curve
        final Matrix diff1 = paramOnly.diffusion(t, z);
        final Matrix diff2 = withCurve.diffusion(t, z);
        for (int i = 0; i < 2; ++i) {
            for (int j = 0; j < 2; ++j) {
                assertEquals("diffusion " + i + " " + j, diff1.get(i, j), diff2.get(i, j), 1e-14);
            }
        }
    }

    @Test
    public void testG2ProcessPhiAndShortRate() {
        QL.info("Testing G2Process phi(t), shortRate(t, z1, z2), and initialValues...");

        final double a = 0.1, sigma = 0.01, b = 0.2, eta = 0.013, rho = -0.5;
        final Handle<YieldTermStructure> curve = makeFlatCurve(0.03);
        final G2Process process = new G2Process(a, sigma, b, eta, rho, curve);

        final double tol = 1e-12;
        for (final double t : new double[] { 0.25, 1.0, 5.0, 10.0 }) {
            assertTight("phi at t=" + t, referencePhi(curve, t, a, sigma, b, eta, rho), process.phi(t), tol);
        }

        // phi(t) is already part of the first component
        for (final double z1 : new double[] { -0.01, 0.0, 0.005 }) {
            for (final double z2 : new double[] { -0.002, 0.0, 0.004 }) {
                assertTight("shortRate(t, z1, z2) should equal z1+z2", z1 + z2, process.shortRate(1.0, z1, z2), tol);
            }
        }

        // z1(0) + z2(0) = phi(0) = f(0,0)
        final Array iv = process.initialValues();
        final double expectedR0 = referencePhi(curve, 0.0, a, sigma, b, eta, rho);
        assertTight("initialValues do not sum to phi(0)", expectedR0, iv.get(0) + iv.get(1), 1e-12);
        assertTight("x0() should equal phi(0) when a curve is set", expectedR0, process.x0(), 1e-12);
        assertEquals("y0() should be zero", 0.0, process.y0(), 1e-14);
    }

    @Test
    public void testG2ProcessPhiMatchesG2Model() {
        QL.info("Testing that G2Process::phi matches the G2 model fitting parameter...");

        final double a = 0.12, sigma = 0.011, b = 0.17, eta = 0.009, rho = -0.3;
        final Handle<YieldTermStructure> curve = makeFlatCurve(0.025);
        final G2Process process = new G2Process(a, sigma, b, eta, rho, curve);
        final TwoFactorModel.ShortRateDynamics dyn = new G2(curve, a, sigma, b, eta, rho).dynamics();

        for (final double t : new double[] { 0.1, 0.5, 2.0, 7.5, 20.0 }) {
            // shortRate(t, 0, 0) is the fitting parameter phi(t)
            assertTight("phi at t=" + t, dyn.shortRate(t, 0.0, 0.0), process.phi(t), 1e-12);
        }
    }

    @Test
    public void testG2ProcessExpectationConsistentWithCurve() {
        QL.info("Testing that G2Process expectation reproduces phi(t)...");

        final G2Process process = new G2Process(0.1, 0.01, 0.2, 0.013, -0.4, makeFlatCurve(0.035));
        final Array iv = process.initialValues();

        for (final double t : new double[] { 0.1, 0.5, 2.0, 5.0, 10.0 }) {
            // E[z1(t) + z2(t)] = phi(t), since z2(0) = 0 and y has mean zero
            final Array e = process.expectation(0.0, iv, t);
            assertTight("E[r(t)] at t=" + t, process.phi(t), e.get(0) + e.get(1), 1e-12);
        }
    }

    @Test
    public void testG2ProcessPhiRequiresTermStructure() {
        QL.info("Testing that G2Process::phi throws without a term structure...");

        final G2Process process = new G2Process(0.1, 0.01, 0.2, 0.013, -0.5);
        assertTrue(process.termStructure().empty());
        assertThrows(LibraryException.class, () -> process.phi(1.0));

        // shortRate does not use the curve
        assertEquals("shortRate(t, z1, z2) should equal z1+z2 with no curve", 0.03,
                process.shortRate(1.0, 0.01, 0.02), 1e-14);

        // without a curve these are two Ornstein-Uhlenbeck factors with mean zero
        final Array iv = process.initialValues();
        assertEquals(0.0, iv.get(0), 1e-14);
        assertEquals(0.0, iv.get(1), 1e-14);
    }

    @Test
    public void testG2ProcessObservesTermStructure() {
        QL.info("Testing that G2Process phi(t) updates when the curve moves...");

        final SimpleQuote rate = new SimpleQuote(0.02);
        final Handle<YieldTermStructure> curve = new Handle<YieldTermStructure>(
                new FlatForward(0, new Target(), new Handle<Quote>(rate), new Actual365Fixed()));
        final G2Process process = new G2Process(0.1, 0.01, 0.2, 0.013, -0.5, curve);

        final double t = 2.0;
        final double phiBefore = process.phi(t);
        rate.setValue(0.05);
        final double phiAfter = process.phi(t);

        // on a flat curve phi rises by as much as the forward rate
        assertTight("G2Process did not respond to term-structure change", 0.03, phiAfter - phiBefore, 1e-10);
    }

    @Test
    public void testG2ProcessPathGeneratorMatchesCurve() {
        QL.info("Testing that MultiPathGenerator on G2Process reproduces the curve-implied short-rate expectation...");

        final G2Process process = new G2Process(0.1, 0.01, 0.2, 0.013, -0.3, makeFlatCurve(0.03));
        final int steps = 50;
        final TimeGrid grid = new TimeGrid(5.0, steps);
        final InverseCumulativeRsg<RandomSequenceGenerator<MersenneTwisterUniformRng>, InverseCumulativeNormal> rsg =
                PseudoRandom.makeSequenceGenerator(process.factors() * steps, 42);
        final MultiPathGenerator<InverseCumulativeRsg<RandomSequenceGenerator<MersenneTwisterUniformRng>,
                InverseCumulativeNormal>> generator = new MultiPathGenerator<>(process, grid, rsg, false);

        final int nPaths = 20000;
        final double[] sumR = new double[steps + 1];
        for (int n = 0; n < nPaths; ++n) {
            final MultiPath mp = generator.next().value();
            for (int i = 0; i <= steps; ++i) {
                sumR[i] += mp.get(0).get(i) + mp.get(1).get(i);
            }
        }

        // with 20000 paths the standard error is well below 5e-4 for these parameters
        for (int i = 0; i <= steps; ++i) {
            assertEquals("mean of r at t=" + grid.get(i), process.phi(grid.get(i)), sumR[i] / nPaths, 5e-4);
        }
    }

    @Test
    public void testG2ForwardProcessPhiAndShortRate() {
        QL.info("Testing G2ForwardProcess phi(t) and shortRate(t, z1, z2)...");

        final double a = 0.1, sigma = 0.01, b = 0.2, eta = 0.013, rho = -0.5;
        final Handle<YieldTermStructure> curve = makeFlatCurve(0.035);
        final G2ForwardProcess fwd = new G2ForwardProcess(a, sigma, b, eta, rho, curve);

        for (final double t : new double[] { 0.25, 1.0, 5.0 }) {
            assertTight("phi at t=" + t, referencePhi(curve, t, a, sigma, b, eta, rho), fwd.phi(t), 1e-12);
            assertTight("shortRate at t=" + t, 0.001, fwd.shortRate(t, 0.002, -0.001), 1e-12);
        }

        // without a curve phi() throws, but shortRate() still works
        final G2ForwardProcess paramOnly = new G2ForwardProcess(a, sigma, b, eta, rho);
        assertTrue(paramOnly.termStructure().empty());
        assertThrows(LibraryException.class, () -> paramOnly.phi(1.0));
        paramOnly.shortRate(1.0, 0.01, 0.01);
    }
}
