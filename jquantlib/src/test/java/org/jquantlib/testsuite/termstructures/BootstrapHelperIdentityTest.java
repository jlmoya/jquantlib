package org.jquantlib.testsuite.termstructures;

import static org.junit.Assert.assertEquals;

import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.termstructures.BootstrapError;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

public class BootstrapHelperIdentityTest {
    @Test
    public void retainsSuppliedHelper() {
        final ReferenceReader ref = ReferenceReader.load("termstructures/bootstrap_helper_identity");
        final var deposit = new DepositRateHelper(0.025, new Euribor6M());
        final var error = new BootstrapError< Discount >(new Discount(), null, deposit, 1);
        assertEquals(ref.getCase("same helper").expectedRaw(), error.helper() == deposit);
    }
}
