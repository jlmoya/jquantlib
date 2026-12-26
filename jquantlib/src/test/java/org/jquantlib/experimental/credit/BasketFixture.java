package org.jquantlib.experimental.credit;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.instruments.Claim;
import org.jquantlib.util.Observer;

/** Owns baskets with private fixture claims, including the two tranches created by a base correlation model. */
public final class BasketFixture implements AutoCloseable {

    private final List<Claim> claims = new ArrayList<>();

    public Basket track(final Basket basket) {
        claims.add(basket.claim());
        return basket;
    }

    @Override
    public void close() {
        // Each fixture creates a fresh claim per parent. Only its current sub-baskets
        // still share that claim when the parent goes out of scope.
        for (final Claim claim : claims) {
            for (final Observer observer : claim.getObservers()) {
                if (observer instanceof final Basket basket) {
                    basket.release();
                }
            }
        }
        claims.clear();
    }
}
