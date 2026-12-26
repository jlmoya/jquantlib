package org.jquantlib.experimental.credit;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Field boundaries of the two simEvent specializations in QuantLib v1.44.1. */
public class SimulationEventTest {

    @Test
    public void defaultEventUsesSixteenBitsPerField() {
        check(new DefaultSimEvent(4095, 4096), 4095, 4096);
        check(new DefaultSimEvent(65535, 65536), 65535, 0);
        check(new DefaultSimEvent(65536, 65537), 0, 1);
        check(new DefaultSimEvent(65537, 65538), 1, 2);
    }

    @Test
    public void randomRecoveryLeavesTwelveBitsPerField() {
        check(new RandomLossLM.LossSimEvent(4095, 4096, 0.5), 4095, 0);
        check(new RandomLossLM.LossSimEvent(4096, 4097, 0.5), 0, 1);
        check(new RandomLossLM.LossSimEvent(65535, 65536, 0.5), 4095, 0);
        check(new RandomLossLM.LossSimEvent(65537, 65538, 0.5), 1, 2);
    }

    private static void check(final DefaultSimEvent event, final int name, final int day) {
        assertEquals(name, event.nameIdx);
        assertEquals(day, event.dayFromRef);
    }
}
