/**
 * Gaussian1D family of one-factor short-rate models (Hull-White generalization with arbitrary volatility term
 * structures and smile-aware swaption pricing).
 *
 * <p>Ported from QuantLib v1.42.1 {@code ql/models/shortrate/onefactormodels/}
 * (commit {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}).
 *
 * <p>Models in this package
 * <ul>
 *   <li>{@link org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gaussian1dModel} — abstract base
 *   <li>{@code Gsr} — Gaussian Short Rate concrete model
 *   <li>{@code MarkovFunctional} — calibration-driven concrete model
 * </ul>
 */
package org.jquantlib.model.shortrate.onefactormodels.gaussian1d;
