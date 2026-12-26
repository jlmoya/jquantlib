package org.jquantlib.methods.finitedifferences;

/** @deprecated The legacy second-difference operator is also available as {@link DPlusMinus}. */
@Deprecated
public class DPlusDMinus extends DPlusMinus {
    public DPlusDMinus(final int gridPoints, final double h) {
        super(gridPoints, h);
    }
}
