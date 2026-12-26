/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.experimental.inflation;

import org.jquantlib.experimental.inflation.InterpolatedYoYOptionletStripper;
import org.jquantlib.experimental.inflation.YoYOptionletStripper;
import org.jquantlib.math.interpolations.factories.Linear;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class YoYOptionletStripperTest {

    @Test
    public void interpolatedYoYOptionletStripper_constructs() {
        final var stripper = new InterpolatedYoYOptionletStripper<Linear>(Linear.class);
        assertNotNull("InterpolatedYoYOptionletStripper should construct",
                stripper);
        assertTrue("Should be a YoYOptionletStripper",
                stripper instanceof YoYOptionletStripper);
    }

    @Test(expected = NullPointerException.class)
    public void strikesBeforeInitialize_throws() {
        // Without initialize(...), the underlying surface is null;
        // strikes() should throw a NullPointerException.
        final var stripper = new InterpolatedYoYOptionletStripper<Linear>(Linear.class);
        stripper.strikes();
    }
}
