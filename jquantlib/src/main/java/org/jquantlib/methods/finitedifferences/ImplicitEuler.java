package org.jquantlib.methods.finitedifferences;

import java.util.List;

/** @deprecated Implicit Euler step for the legacy finite-difference framework. */
@Deprecated
public class ImplicitEuler<T extends Operator> extends MixedScheme<T> {
    public ImplicitEuler(final T operator, final List<BoundaryCondition<T>> conditions) {
        super(operator, 1.0, conditions);
    }
}
