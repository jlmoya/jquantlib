# JQuantLib

[![Maven Central](https://img.shields.io/maven-central/v/cc.sosonline.jquantlib/jquantlib)](https://central.sonatype.com/artifact/cc.sosonline.jquantlib/jquantlib)
[![Build](https://github.com/jlmoya/jquantlib/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/jlmoya/jquantlib/actions/workflows/build.yml)
[![JDK](https://img.shields.io/badge/JDK-25-orange)](https://openjdk.org/projects/jdk/25/)
[![License](https://img.shields.io/badge/license-BSD--3--Clause-green)](LICENSE)

[JQuantLib 1.44.1](https://central.sonatype.com/artifact/cc.sosonline.jquantlib/jquantlib/1.44.1) is a pure-Java port of [QuantLib](https://www.quantlib.org/) for pricing instruments, building yield curves and measuring risk.
It follows **C++ QuantLib v1.44.1** and requires Java 25 or later.

[Try the new examples](#try-the-new-1441-features) for joint settlement, stepwise yields and Euribor stub coupons.
The [upgrade guide](docs/migration/v1.44-release-notes.md) covers API changes, pricing corrections and differences that can affect existing calculations.

[User guide](https://github.com/jlmoya/jquantlib/wiki) · [Pricing tutorial](https://github.com/jlmoya/jquantlib/wiki/First-option) · [API index](https://github.com/jlmoya/jquantlib/wiki/API-index) · [Sample catalog](https://github.com/jlmoya/jquantlib/wiki/Sample-catalog)

## Install

For Maven, add this dependency to your POM.

```xml
<dependency>
    <groupId>cc.sosonline.jquantlib</groupId>
    <artifactId>jquantlib</artifactId>
    <version>1.44.1</version>
</dependency>
```

For Gradle, add `implementation("cc.sosonline.jquantlib:jquantlib:1.44.1")`.
The first three version numbers identify the QuantLib release. A fourth number identifies a Java-specific revision.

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

### Try the new 1.44.1 features

Run any of these classes in your IDE or open **Sample Programs** in the [showcase](jquantlib-showcase/README.md).
Each uses fixed dates and illustrative rates. The [tests](jquantlib-samples/src/test/java/org/jquantlib/samples/TestReleaseExamples.java)
compare the results with C++ QuantLib 1.44.1.

| Program | What to look for |
|---|---|
| [JointSettlement](jquantlib-samples/src/main/java/org/jquantlib/samples/JointSettlement.java) | Count two business days when both exchanges are open. The Philippine holiday moves the June settlement to 15 June. Malaysia Day moves the September settlement to 17 September. |
| [StepwiseYields](jquantlib-samples/src/main/java/org/jquantlib/samples/StepwiseYields.java) | The same 4.50% yield gives a value of 100.563969 with simple interest on the first interval and 100.618314 on the last. Compare modified duration and convexity too. |
| [StubCoupons](jquantlib-samples/src/main/java/org/jquantlib/samples/StubCoupons.java) | The 82-day coupon ends between two Euribor maturities. Choosing the nearest tenor pays EUR 0.698433 per 100. Interpolating the two fixings by maturity date pays EUR 0.645820. |

### Other samples

The executable examples keep the QuantLib workloads. In the output tests, GlobalOptimizer runs
dimensions 3 and 10 with a fixed firefly seed. MarketModels uses 512 training paths, 512 pricing
paths for the floater or 128 for the Bermudan, 128 vega paths and 8 outer by 15 inner paths.
The C++ comparison uses the same inputs. Its [longer example probe](migration-harness/cpp/probes/samples/longer_examples_probe.cpp)
uses selected elementary functions from `sample_math.cpp` to reproduce the optimizer and calibration
steps. These comparisons cover the smaller runs. They do not measure full-size simulation results.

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

The tests use C++ QuantLib v1.44.1 as the reference for numerical results, error messages and public behavior.
[Known differences and inherited defects](docs/migration/v1.44-analysis/h-open-findings.md) include cases in which
C++ leaves a value undefined.

- **Reference data.** C++ programs in `migration-harness/cpp/probes` produce JSON files in `migration-harness/references`.
  Each probe runs three times. Only the generation timestamp may change.
- **Precision.** Tests use exact comparisons or a bound of 1e-14 plus 1e-12 times the absolute reference value.
  The [upgrade notes](docs/migration/v1.44-release-notes.md) explain the larger measured differences.
- **Coverage.** The migration checks compare class names, public method names, reviewed refusals and 1,564 C++ test
  cases. The [case inventory](migration-harness/cases-without-a-test.csv) explains the three exceptions.
  Numerical tests check behavior separately from the name checks.
- **Platforms.** Migration builds run on Linux and macOS. `JQuantMath` supplies elementary functions based on
  [CORE-MATH](https://core-math.gitlabpages.inria.fr/) to reduce platform-dependent rounding.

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
mvn test                                                   # all modules
mvn -pl jquantlib test -Dtest='EuropeanOptionTest'        # one class
```

The tests do not need C++. To build the C++ side, for new probes only: `git submodule update --init`, then `bash migration-harness/setup.sh`;
`./migration-harness/regenerate.py` compares every reference with what C++ returns now. [`RELEASING.md`](RELEASING.md) describes a release.

## Sister project

[PQuantLib](https://github.com/jlmoya/pquantlib) is the Python port of the same version of QuantLib. The two ports share many C++ probes. Each also has
its own fixtures and tests. A defect found in one port is checked in the other.

## License and thanks

BSD-3-Clause, like QuantLib. The parts that follow [Boost](https://www.boost.org/) and CORE-MATH carry their notices too; all of them are in
[`LICENSE`](LICENSE). Thanks to the [QuantLib](https://www.quantlib.org/) team, whose work this is a translation of, to the CORE-MATH project, and to
Richard Gomes and the other authors of the first JQuantLib (2007 to 2021), on whose code this one is built.
