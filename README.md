# JQuantLib

[![Maven Central](https://img.shields.io/maven-central/v/cc.sosonline.jquantlib/jquantlib)](https://central.sonatype.com/artifact/cc.sosonline.jquantlib/jquantlib)
[![Build](https://github.com/jlmoya/jquantlib/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/jlmoya/jquantlib/actions/workflows/build.yml)
[![JDK](https://img.shields.io/badge/JDK-25-orange)](https://openjdk.org/projects/jdk/25/)
[![License](https://img.shields.io/badge/license-BSD--3--Clause-green)](LICENSE)

A pure-Java port of [QuantLib](https://www.quantlib.org/), the open-source C++ library for quantitative finance. This version follows
**C++ QuantLib v1.44.1**.

```xml
<dependency>
    <groupId>cc.sosonline.jquantlib</groupId>
    <artifactId>jquantlib</artifactId>
    <version>1.44.1</version>
</dependency>
```

Gradle: `implementation("cc.sosonline.jquantlib:jquantlib:1.44.1")`. It needs Java 25 or later. The first three numbers of the version are the
QuantLib release it follows; a fourth one counts corrections of the port in between.

## Example

```java
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.instruments.EuropeanOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;

public class Example {
    public static void main(final String[] args) {
        final Date today = new Date(15, Month.June, 2026);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();

        final var process = new BlackScholesMertonProcess(
                new Handle<>(new SimpleQuote(100.0)),
                new Handle<>(new FlatForward(today, 0.00, dc)),
                new Handle<>(new FlatForward(today, 0.05, dc)),
                new Handle<>(new BlackConstantVol(today, new NullCalendar(), 0.20, dc)));

        final var option = new EuropeanOption(
                new PlainVanillaPayoff(Option.Type.Call, 100.0), new EuropeanExercise(today.add(365)));
        option.setPricingEngine(new AnalyticEuropeanEngine(process));

        System.out.printf("NPV=%.4f  delta=%.4f  vega=%.4f%n", option.NPV(), option.delta(), option.vega());
    }
}
```

It prints `NPV=10.4506  delta=0.6368  vega=37.5240`.

## Sample programs

Each class in [jquantlib-samples](jquantlib-samples/src/main/java/org/jquantlib/samples) has a `main` method.
Run `org.jquantlib.samples.AllSamples` for the console examples.

| Topic | Programs |
|---|---|
| Bonds and credit | `Bonds`, `CallableBonds`, `ConvertibleBonds`, `FittedBondCurve`, `Repo`, `CDS`, `CVAIRS`, `BasketLosses`, `LatentModels` |
| Interest rates | `FRA`, `Swap`, `BermudanSwaption`, `Gaussian1dModels`, `MarketModels`, `MulticurveBootstrapping`, `YieldCurveTermStructures` |
| Options and hedging | `AsianOptions`, `EquityOptions`, `CoxRossWithHullWhite`, `DiscreteHedging`, `Replication`, `VolatilityTermStructures` |
| Dates and numerical methods | `Calendars`, `Dates`, `GlobalOptimizer`, `MultidimIntegrals`, `Processes`, `SobolChartSample` |

`AllSamples` uses a smaller swaption tree, runs the optimizers in 3 and 10 dimensions and uses fewer market-model paths.
Run those classes individually for the full QuantLib sizes. `MarketModels.bermudan()` runs the separate Bermudan case.
`SobolChartSample` opens a window and runs separately.

## How it is checked

C++ is the source of truth: signatures, results, error messages and even known defects of QuantLib v1.44.1 are the same here.

- **Numbers.** Small C++ programs (`migration-harness/cpp/probes`) are built against the pinned QuantLib and write their results to JSON files
  (`migration-harness/references`). The tests compare with these numbers. No expected value comes from the port itself.
- **Limits.** A comparison is exact, or within 1e-12 relative or 1e-14 absolute. Where that is impossible, the limit is no wider than what C++'s own
  result moves by when its inputs change in the last bit, and the measured number stands beside it.
- **C++'s own tests.** The test suite of QuantLib is ported case by case.
- **Completeness.** `migration-harness/check_coverage.py` compares the classes of both libraries, and `check_test_cases.py` the test cases. Both have to
  find nothing missing.
- **Systems.** All of it runs on Linux and macOS for every change.

`java.lang.Math` may be off by one in the last digit, and differently on every platform. So `exp`, `log`, `pow`, `sin`, `cos`, `sinh`, `cosh` and `tanh`
come from `JQuantMath`, a port of [CORE-MATH](https://core-math.gitlabpages.inria.fr/), which rounds correctly for every input.

## The repository

| Folder | Content |
|---|---|
| `jquantlib/` | the library, the only module that is published |
| `jquantlib-contrib/`, `jquantlib-helpers/` | additions that C++ QuantLib does not have, and classes that it no longer has |
| `jquantlib-samples/` | C++'s example programs in Java |
| `jquantlib-showcase/` | an interactive demo in the browser, see its [README](jquantlib-showcase/README.md) |
| `migration-harness/` | the pinned C++ library (a git submodule), the probes, their results and the checks |
| `docs/migration/` | plans and notes; [`history.md`](docs/migration/history.md) tells how the port was rebuilt |

## Working on it

```bash
git clone git@github.com:jlmoya/jquantlib.git
cd jquantlib
mvn -pl jquantlib test                                    # the whole suite
mvn -pl jquantlib test -Dtest='EuropeanOptionTest'        # one class
```

The tests do not need C++. To build the C++ side, for new probes only: `git submodule update --init`, then `bash migration-harness/setup.sh`;
`./migration-harness/regenerate.py` compares every reference with what C++ returns now. [`RELEASING.md`](RELEASING.md) describes a release.

## Sister project

[PQuantLib](https://github.com/jlmoya/pquantlib) is the Python port of the same version of QuantLib. Both use the same method and the same probes, and a
defect found in one is looked for in the other.

## License and thanks

BSD-3-Clause, like QuantLib. The parts that follow [Boost](https://www.boost.org/) and CORE-MATH carry their notices too; all of them are in
[`LICENSE`](LICENSE). Thanks to the [QuantLib](https://www.quantlib.org/) team, whose work this is a translation of, to the CORE-MATH project, and to
Richard Gomes and the other authors of the first JQuantLib (2007 to 2021), on whose code this one is built.
