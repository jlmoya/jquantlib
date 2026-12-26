/**
 * Gaussian Short Rate stochastic process for the Gsr model.
 *
 * <p>Ported from QuantLib {@code ql/processes/gsrprocess*.{hpp,cpp}}.
 *
 * <ul>
 *   <li>{@link org.jquantlib.processes.gsr.GsrProcessCore} — analytical
 *       drift/diffusion/expectation/variance, revZero-aware caching</li>
 *   <li>{@link org.jquantlib.processes.gsr.GsrProcess} — ForwardMeasureProcess1D
 *       wrapper for Monte Carlo / lattices</li>
 * </ul>
 */
package org.jquantlib.processes.gsr;
