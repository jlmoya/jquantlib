/*
 Copyright (C) 2009 Ueli Hofstetter

 This source code is release under the BSD License.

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

package org.jquantlib.cashflow;

import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;

/**
 * Base pricer for vanilla CMS coupons
 *
 * @author Ueli Hofstetter
 */
public abstract class CmsCouponPricer extends FloatingRateCouponPricer {

    private Handle< SwaptionVolatilityStructure > swaptionVol_;

    public CmsCouponPricer(final Handle< SwaptionVolatilityStructure > swaptionVol) {
        this.swaptionVol_ = swaptionVol;
        this.swaptionVol_.addObserver(this);
    }

    public CmsCouponPricer() {
        this(new Handle< SwaptionVolatilityStructure >());
    }

    public Handle< SwaptionVolatilityStructure > swaptionVolatility() {
        return swaptionVol_;
    }

    public void setSwaptionVolatility(final Handle< SwaptionVolatilityStructure > swaptionVol) {
        this.swaptionVol_.deleteObserver(this);
        this.swaptionVol_ = swaptionVol;
        this.swaptionVol_.addObserver(this);
        update();
    }

    public void setSwaptionVolatility() {
        setSwaptionVolatility(new Handle< SwaptionVolatilityStructure >());
    }

    //
    // implements Observer
    //

    @Override
    public void update() {
        notifyObservers();
    }

}
