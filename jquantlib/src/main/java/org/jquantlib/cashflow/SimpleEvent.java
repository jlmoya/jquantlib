/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.cashflow;

import org.jquantlib.time.Date;

/** An event that is nothing but a date, used to find out whether that date has passed. */
public class SimpleEvent extends Event {

    private final Date date;

    public SimpleEvent(final Date date) {
        this.date = date.clone();
    }

    @Override
    public Date date() {
        return date.clone();
    }
}
