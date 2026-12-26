/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
*/

/*
 Copyright (C) 2014 Jose Aparicio
*/

package org.jquantlib.experimental.credit;

import org.jquantlib.Settings;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.time.Date;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Base Correlation loss model; interpolation is performed by portfolio (live)
 * amount percentage.
 *
 * <p>Port of {@code BaseCorrelationLossModel<BaseModel_T, Corr2DInt_T>} in
 * {@code ql/experimental/credit/basecorrelationlossmodel.hpp}. The base model is a template argument in C++, with a
 * specialisation for each; here it is a function that makes the model from a correlation quote and the recoveries. The
 * default is {@link GaussianLHPLossModel}, the C++ typedef {@code GaussianLHPFlatBCLM}. The interpolation is that of
 * the {@link BaseCorrelationTermStructure}.
 *
 * <p>Mechanics (identical to C++): given a basket, the model computes the
 * remaining attachment/detachment ratios, builds two equity sub-baskets
 * {@code [0, attachRatio]} and {@code [0, detachRatio]}, each driven by a
 * base model reading a local correlation
 * {@link SimpleQuote}. The expected tranche loss is the difference of the two
 * equity-tranche expected losses, each evaluated at the base correlation
 * interpolated off the surface at that loss level and date:
 * {@code ETL = EL([0,detach]; rho(d,detachRatio)) - EL([0,attach]; rho(d,attachRatio))}.
 */
public class BaseCorrelationLossModel extends DefaultLossModel implements AutoCloseable {

    /** Correlation buffer to pick up values from the surface and trigger calculation. */
    private final SimpleQuote localCorrelationAttach_;
    private final SimpleQuote localCorrelationDetach_;
    private final List< Double > recoveries_;
    private final Handle< BaseCorrelationTermStructure > correlTS_;

    private double attachRatio_;
    private double detachRatio_;
    private double remainingNotional_;

    /** Models of equity baskets. */
    private Basket basketAttach_;
    private Basket basketDetach_;
    private final BiFunction< Handle< Quote >, List< Double >, ? extends DefaultLossModel > baseModel_;

    public BaseCorrelationLossModel(final Handle< BaseCorrelationTermStructure > correlTS,
            final List< Double > recoveries) {
        this(correlTS, recoveries, GaussianLHPLossModel::new);
    }

    /**
     * @param correlTS   base correlation surface
     * @param recoveries recovery rate of each name
     * @param baseModel  makes the loss model of an equity tranche from its correlation and the recoveries
     */
    public BaseCorrelationLossModel(final Handle< BaseCorrelationTermStructure > correlTS,
            final List< Double > recoveries,
            final BiFunction< Handle< Quote >, List< Double >, ? extends DefaultLossModel > baseModel) {
        this.baseModel_ = baseModel;
        this.localCorrelationAttach_ = new SimpleQuote(0.0);
        this.localCorrelationDetach_ = new SimpleQuote(0.0);
        this.recoveries_ = new ArrayList<>(recoveries);
        this.correlTS_ = correlTS;
        correlTS.addObserver(this);
        new Settings().evaluationDate().addObserver(this);
    }

    /** End this model's subscriptions and release its two private equity baskets. */
    @Override
    public void close() {
        new Settings().evaluationDate().deleteObserver(this);
        correlTS_.deleteObserver(this);
        closeTranches();
        basket = null;
    }

    private void closeTranches() {
        if ( basketAttach_ != null ) {
            basketAttach_.close();
            basketAttach_ = null;
        }
        if ( basketDetach_ != null ) {
            basketDetach_.close();
            basketDetach_ = null;
        }
    }

    /** React to base-correl surface notifications (quotes or reference date). */
    @Override
    public void update() {
        setupModels();
        // tell basket to notify instruments, etc, that we are invalid
        if ( basket != null ) {
            basket.notifyObservers();
        }
    }

    /** Update model caches after basket assignment. Mirrors C++ {@code resetModel()}. */
    @Override
    protected void resetModel() {
        remainingNotional_ = basket.remainingNotional();
        attachRatio_ = basket.remainingAttachmentAmount() / remainingNotional_;
        detachRatio_ = basket.remainingDetachmentAmount() / remainingNotional_;

        closeTranches();
        basketAttach_ = new Basket(basket.refDate(), basket.remainingNames(), basket.remainingNotionals(),
                basket.pool(), 0.0, attachRatio_, basket.claim());
        basketDetach_ = new Basket(basket.refDate(), basket.remainingNames(), basket.remainingNotionals(),
                basket.pool(), 0.0, detachRatio_, basket.claim());
        setupModels();
    }

    /** Sets up attach/detach models. Gets called on basket update. */
    protected void setupModels() {
        if ( basketAttach_ == null || basketDetach_ == null ) {
            return; // not yet bound to a basket
        }
        basketAttach_.setLossModel(baseModel_.apply(new Handle< Quote >(localCorrelationAttach_), recoveries_));
        basketDetach_.setLossModel(baseModel_.apply(new Handle< Quote >(localCorrelationDetach_), recoveries_));
    }

    /**
     * Expected tranche loss on the live part of the basket. Mirrors C++
     * {@code BaseCorrelationLossModel::expectedTrancheLoss}.
     */
    @Override
    public double expectedTrancheLoss(final Date d) {
        final double correlK1 = correlTS_.currentLink().correlation(d, attachRatio_);
        final double correlK2 = correlTS_.currentLink().correlation(d, detachRatio_);

        // reset correl and call base models which have the different baskets associated.
        localCorrelationAttach_.setValue(correlK1);
        final double expLossK1 = basketAttach_.expectedTrancheLoss(d);
        localCorrelationDetach_.setValue(correlK2);
        final double expLossK2 = basketDetach_.expectedTrancheLoss(d);
        return expLossK2 - expLossK1;
    }

    /** Read-only access to the local attach-correlation quote (for testing/inspection). */
    public Quote localCorrelationAttach() {
        return localCorrelationAttach_;
    }

    /** Read-only access to the local detach-correlation quote (for testing/inspection). */
    public Quote localCorrelationDetach() {
        return localCorrelationDetach_;
    }
}
