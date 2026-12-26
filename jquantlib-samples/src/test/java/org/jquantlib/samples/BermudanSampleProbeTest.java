/*
 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.samples;

import java.io.IOException;

import org.jquantlib.SavedSettings;
import org.junit.Test;

public class BermudanSampleProbeTest {

    @Test
    public void pricesWithDefaultTree() throws IOException {
        try (final SavedSettings saved = new SavedSettings()) {
            SampleOutputTest.checkBermudanSwaption("BermudanSwaption", new BermudanSwaption());
        }
    }
}
