package org.jquantlib.testsuite.math.randomnumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.jquantlib.experimental.math.ClaytonCopulaRng;
import org.jquantlib.experimental.math.FarlieGumbelMorgensternCopulaRng;
import org.jquantlib.experimental.math.FrankCopulaRng;
import org.jquantlib.experimental.math.PolarStudentTRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.math.randomnumbers.RandomSequenceGenerator;
import org.jquantlib.math.randomnumbers.RandomizedLDS;
import org.junit.Test;

/** QuantLib v1.44.1 copied_generators_probe, seed 42, one warm-up draw and four interleaved rounds. */
public class RandomizedGeneratorOwnershipTest {

    private static final double[] MT = { 0.7965429843170568, 0.9507143116788939, 0.18343478778842837, 0.7319939384469762 };
    private static final double[][] UNIFORMS = new double[][] {
            { 0.18343478778842837, 0.7319939384469762, 0.7796909975586459 },
            { 0.5986584863858297, 0.5968501615570858, 0.1560186386341229 },
            { 0.4458327576285228, 0.1559945238986984, 0.09997492062393576 },
            { 0.058083611191250384, 0.45924888795707375, 0.8661761487601325 } };

    @Test
    public void student() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new PolarStudentTRng(5.0, source);
        final var b = new PolarStudentTRng(5.0, source);
        final double[][] expected = new double[][] {
            { 0.6110875409676608 },
            { 0.5356945854605493 },
            { -1.1950347507853778 },
            { -1.2795676251535428 } };
        for (int i = 0; i < expected.length; ++i) {
            assertEquals(expected[i][0], a.next().value(), 1e-14);
            assertEquals(expected[i][0], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void clayton() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new ClaytonCopulaRng(source, 1.5);
        final var b = new ClaytonCopulaRng(source, 1.5);
        final double[][] expected = new double[][] {
            { 0.7965429843170568, 0.9721301377683031 },
            { 0.18343478778842837, 0.42413908947193435 },
            { 0.7796909975586459, 0.7552421733510891 },
            { 0.5968501615570858, 0.32318824545852565 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.next().value(), 1e-14);
            assertArrayEquals(expected[i], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void frank() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new FrankCopulaRng(source, 1.5);
        final var b = new FrankCopulaRng(source, 1.5);
        final double[][] expected = new double[][] {
            { 0.7965429843170568, 0.9650638048701636 },
            { 0.18343478778842837, 0.624074531093453 },
            { 0.7796909975586459, 0.6867082866440721 },
            { 0.5968501615570858, 0.18474478621927393 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.next().value(), 1e-14);
            assertArrayEquals(expected[i], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void farlieGumbelMorgenstern() {
        final var source = new MersenneTwisterUniformRng(42);
        source.nextReal();
        final var a = new FarlieGumbelMorgensternCopulaRng(source, 0.5);
        final var b = new FarlieGumbelMorgensternCopulaRng(source, 0.5);
        final double[][] expected = new double[][] {
            { 0.7965429843170568, 0.9616504731425778 },
            { 0.18343478778842837, 0.6610649435507826 },
            { 0.7796909975586459, 0.6613039643997144 },
            { 0.5968501615570858, 0.16966261968256702 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.next().value(), 1e-14);
            assertArrayEquals(expected[i], b.next().value(), 1e-14);
            assertEquals(MT[i], source.nextReal(), 0.0);
        }
    }

    @Test
    public void randomizedSobol() {
        final var source = new RandomSequenceGenerator<MersenneTwisterUniformRng>(
                MersenneTwisterUniformRng.class, 3, 42L);
        source.nextSequence();
        final var a = new RandomizedLDS(() -> RandomizedLDS.sobolAdapter(3, 42), source);
        final var b = new RandomizedLDS(() -> RandomizedLDS.sobolAdapter(3, 42), source);
        final double[][] expected = new double[][] {
            { 0.6834347877884284, 0.23199393844697624, 0.2796909975586459 },
            { 0.9334347877884284, 0.9819939384469762, 0.5296909975586459 },
            { 0.43343478778842837, 0.48199393844697624, 0.029690997558645904 },
            { 0.5584347877884284, 0.10699393844697624, 0.4046909975586459 } };
        for (int i = 0; i < expected.length; ++i) {
            assertArrayEquals(expected[i], a.nextSequence(), 1e-14);
            assertArrayEquals(expected[i], b.nextSequence(), 1e-14);
            assertArrayEquals(UNIFORMS[i], source.nextSequence().value(), 0.0);
        }
    }
}
