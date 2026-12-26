/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.exercise;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.exercise.RebatedExercise;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.testsuite.util.DateCopies;
import org.jquantlib.testsuite.util.DateCopies.Given;
import org.jquantlib.time.Date;
import org.junit.Test;

/** An exercise owns its dates, as in C++ where a date is a value. */
public class ExerciseDatesTest {

    @Test
    public void keepsItsDates() {
        final DateCopies copies = new DateCopies();
        copies.check("European", given -> new EuropeanExercise(given.day(365)));
        copies.check("American", given -> new AmericanExercise(given.day(0), given.day(365)));
        copies.check("American with one date", given -> new AmericanExercise(given.day(365)));
        copies.check("Bermudan", given -> new BermudanExercise(new Date[] {given.day(200), given.day(100)}));
        copies.check("swing", given -> new SwingExercise(new Date[] {given.day(100), given.day(200)}));
        copies.check("swing with steps", given -> new SwingExercise(given.day(0), given.day(3), 40000));
        copies.check("rebated",
                given -> new RebatedExercise(new BermudanExercise(new Date[] {given.day(100), given.day(200)})));
        copies.assertAllOwned();
    }

    @Test
    public void handsOutCopies() {
        final Given given = new Given();
        for (final Exercise e : List.of(new EuropeanExercise(given.day(365)),
                new AmericanExercise(given.day(0), given.day(365)),
                new BermudanExercise(new Date[] {given.day(100), given.day(200)}),
                new SwingExercise(given.day(0), given.day(3), 40000))) {
            final String dates = e.dates().toString();
            for (int i = 0; i < e.size(); ++i) {
                e.date(i).addAssign(1000);
            }
            e.lastDate().addAssign(1000);
            assertEquals(e.getClass().getSimpleName(), dates, e.dates().toString());
        }
    }

    /** The rebated exercise is a copy of the other one. */
    @Test
    public void rebatedExerciseHasDatesOfItsOwn() {
        final Exercise bermudan = new BermudanExercise(new Date[] {new Given().day(100), new Given().day(200)});
        final Exercise rebated = new RebatedExercise(bermudan);
        final String dates = rebated.dates().toString();
        bermudan.dates().get(0).addAssign(1000);
        assertEquals(dates, rebated.dates().toString());
    }
}
