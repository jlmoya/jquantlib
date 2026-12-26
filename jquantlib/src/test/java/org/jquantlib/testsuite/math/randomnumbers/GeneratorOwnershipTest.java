package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.BoxMullerGaussianRng;
import org.jquantlib.math.randomnumbers.CLGaussianRng;
import org.jquantlib.math.randomnumbers.HaltonRsg;
import org.jquantlib.math.randomnumbers.InverseCumulative;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.InverseCumulativeRsg;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.randomnumbers.Xoshiro256StarStarUniformRng;
import org.jquantlib.math.randomnumbers.ZigguratGaussianRng;
import org.junit.Test;

/** QuantLib v1.44.1 copied_generators_probe, seed 42, one warm-up draw and four interleaved rounds. */
public class GeneratorOwnershipTest {

    private static final double[] MT = { 0.7965429843170568, 0.9507143116788939, 0.18343478778842837, 0.7319939384469762 };
    private static final double[] XOSHIRO = { 0.37898025066266866, 0.6800434110281395, 0.9246929453253876, 0.9918039142821029 };
    private static final double[][] UNIFORMS = new double[][] {
            { 0.18343478778842837, 0.7319939384469762, 0.7796909975586459 },
            { 0.5986584863858297, 0.5968501615570858, 0.1560186386341229 },
            { 0.4458327576285228, 0.1559945238986984, 0.09997492062393576 },
            { 0.058083611191250384, 0.45924888795707375, 0.8661761487601325 } };

    @Test
    public void boxMuller() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new BoxMullerGaussianRng<>(source);
        final var b = new BoxMullerGaussianRng<>(source);
        final double[][] expected = new double[][] {
            { -0.7938134087002765 },
            { 0.5817439566079542 },
            { 1.363072030790706 },
            { 0.4808114117597673 } };
        for (int i = 0; i < expected.length; ++i) {
            assertEquals(expected[i][0], a.next().value(), 1e-14);
            assertEquals(expected[i][0], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void centralLimit() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new CLGaussianRng<>(source);
        final var b = new CLGaussianRng<>(source);
        final double[][] expected = new double[][] {
            { -0.446209880290553 },
            { 0.36342385644093156 },
            { -0.9937436899635941 },
            { -1.6419570166617632 } };
        for (int i = 0; i < expected.length; ++i) {
            assertEquals(expected[i][0], a.next().value(), 1e-14);
            assertEquals(expected[i][0], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void inverse() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new InverseCumulativeRng<>(source, new InverseCumulativeNormal());
        final var b = new InverseCumulativeRng<>(source, new InverseCumulativeNormal());
        final double[][] expected = new double[][] {
            { 0.8293364834726858 },
            { 1.6518193787298954 },
            { -0.9023526306658766 },
            { 0.6188546400812096 } };
        for (int i = 0; i < expected.length; ++i) {
            assertEquals(expected[i][0], a.next().value(), 1e-14);
            assertEquals(expected[i][0], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void sequence() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 3, source);
        final var b = new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 3, source);
        final double[][] expected = new double[][] {
            { 0.7965429843170568, 0.9507143116788939, 0.18343478778842837 },
            { 0.7319939384469762, 0.7796909975586459, 0.5986584863858297 },
            { 0.5968501615570858, 0.1560186386341229, 0.4458327576285228 },
            { 0.1559945238986984, 0.09997492062393576, 0.058083611191250384 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.nextSequence().value(), 1e-14);
            assertArrayEquals(expected[i], b.nextSequence().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void inverseSequence() {
        final var source = new RandomSequenceGenerator<MersenneTwisterUniformRng>(
                MersenneTwisterUniformRng.class, 3, 42L);
        source.nextSequence();
        final var a = new InverseCumulativeRsg<>(source, new InverseCumulativeNormal());
        final var b = new InverseCumulativeRsg<>(source, new InverseCumulativeNormal());
        final double[][] expected = new double[][] {
            { -0.9023526306658766, 0.6188546400812096, 0.7711500362518082 },
            { 0.24987627978810856, 0.24520245306794447, -1.0109564443577614 },
            { -0.13619703980908432, -1.0110572131821498, -1.2816944810144082 },
            { -1.5710664158577925, -0.1023261798222357, 1.1084959155303447 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.nextSequence().value(), 1e-14);
            assertArrayEquals(expected[i], b.nextSequence().value(), 1e-14);
            assertArrayEquals(UNIFORMS[i], source.nextSequence().value(), 0.0);
        }
    }

    @Test
    public void ziggurat() {
        final var source = new Xoshiro256StarStarUniformRng(42);
        source.nextReal();
        final var a = new ZigguratGaussianRng(source);
        final var b = new ZigguratGaussianRng(source);
        final double[][] expected = new double[][] {
            { -0.3749010511721395 },
            { 0.47311255650190887 },
            { 1.115995103313256 },
            { 1.7034044775475974 } };
        for (int i = 0; i < expected.length; ++i) {
            assertEquals(expected[i][0], a.nextReal(), 1e-14);
            assertEquals(expected[i][0], b.nextReal(), 1e-14);
            assertEquals(XOSHIRO[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void copyAcrossTwist() {
        final var source = new MersenneTwisterUniformRng(42);
        for (int i = 0; i < 623; ++i) {
            source.nextReal();
        }
        final var sequence = new RandomSequenceGenerator<>(MersenneTwisterUniformRng.class, 3, source);
        final double[] expected = { 0.25086053309496492, 0.025350743089802563, 0.18433367309626192 };
        assertArrayEquals(expected, sequence.nextSequence().value(), 0.0);
        for (final double value : expected) {
            assertEquals(value, source.nextReal(), 0.0);
        }
    }

    @Test
    public void advancedSobol() {
        final var source = new SobolRsg(3, 42);
        source.nextSequence();
        final InverseCumulative identity = x -> x;
        final var sequence = new InverseCumulativeRsg<>(source, identity);
        final double[] expected = { 0.75, 0.25, 0.75 };
        assertArrayEquals(expected, sequence.nextSequence().value(), 0.0);
        assertArrayEquals(expected, source.nextSequence().value(), 0.0);
    }

    @Test
    public void advancedHalton() {
        final var source = new HaltonRsg(5, 42, true, true);
        source.nextSequence();
        final InverseCumulative identity = x -> x;
        final var sequence = new InverseCumulativeRsg<>(source, identity);
        final double[] expected = { 0.866536870948039, 0.23210740005154173, 0.19819833259580566, 0.20437148488903242, 0.8274365143722975 };
        assertArrayEquals(expected, sequence.nextSequence().value(), 0.0);
        assertArrayEquals(expected, source.nextSequence().value(), 0.0);
    }
}
