# Slice e-time-tests: ql/time and the test-suite, v1.43 -> v1.44.1

Sources read at Java `68590c55` and Python `0dba816`. While this was being written both repos moved to branch migration/v1.44 (Java `58572b7a`, Python `d54628e`, CI commits by someone else). C++ from the local bare clone only. Nothing in either repo was changed.
Path shorthand: `J/` = jquantlib/jquantlib/src/main/java/org/jquantlib, `P/` = pquantlib/pquantlib/src/pquantlib, `JT/` = jquantlib/jquantlib/src/test/java/org/jquantlib/testsuite.

## 0. Headline

1. The upstream calendar delta is small: 6 calendars get rule changes, 2 are new. Neither port has any of it.
2. **The Java port is not at v1.43 for calendars.** 18 calendar classes (24 markets) return a different holiday set from C++ v1.43. Several are still the 0.9.7 tables. This is independent of the retarget and blocks a "v1.43" or "v1.44.1" release claim. Python matches v1.43.
3. The test-suite goes from 1332 to 1564 cases: 236 added, 4 removed, no plain rename.

## 1. Method (so the claims can be weighed)

- The C++ `isBusinessDay` bodies at both tags were translated statically to Python (`analysis/work/ccal.py`). For the changed calendars the v1.43 translation reproduces the C++-generated reference exactly: `pquantlib/migration-harness/references/v143/time/calmarkets.json` (1901-2099) for five, `references/time/calendars/all.json` (2020-2030) for South Africa. The v1.43 -> v1.44.1 dates below are the difference of the two translations. They are not C++ output; the re-pinned probe remains the oracle.
- The Java `isBusinessDay` bodies were translated the same way (`jcal.py`) and compared with the same references. 47 Java markets match exactly, which validates the translator; each group of mismatches was then read in the source.
- For the six changed calendars the real Python classes were imported read-only (`python3 -B`) and compared over 1901-2099. All equal C++ v1.43.
- No C++ was compiled, no Java was run, no test suite was run.

## 2. ql/time, file by file (29 files)

Refactor, comment, include or build only, no port work (15): `Makefile.am`, `all.hpp`, `argentina.hpp`, `bespokecalendar.hpp` (constructor now `explicit`), `islamicholidays.cpp` (`<vector>`), `saudiarabia.hpp`, `singapore.hpp`, `sweden.hpp`, `thailand.cpp`, `thailand.hpp`, `turkey.cpp`, `thirty360.hpp`, `schedule.cpp`, `schedule.hpp` (`ext::optional` -> `std::optional`), `date.cpp` (re-entrant localtime in `Date::todaysDate()`; Java uses `java.util.Calendar` at `J/time/Date.java:378`, Python `datetime.date.today()` at `P/time/date.py:208`, neither has the shared-buffer problem).

"22 changed calendars" in the brief is 22 changed *files* under `ql/time/calendars`. Only 6 existing calendars change a rule. South Korea has two commits (#2680, #2741) that cancel out: `southkorea.cpp` is identical at both tags.

### 2.1 Calendars with rule changes

| calendar | C++ v1.44.1 | exact change | Java today | Python today |
|---|---|---|---|---|
| Hong Kong | `hongkong.cpp:417`, #2673 | adds a 2026 block: 17, 18, 19 Feb; 7 Apr; 25 May; 19 Jun; 19 Oct | absent. `J/time/calendars/HongKong.java:111` stops at 2008, see section 3 | absent. `P/time/calendars/hong_kong.py:254` ends at 2025 |
| Indonesia | `indonesia.cpp:56,58,281-586`, #2676 | 1 May becomes rule-based from 2014 (was a 2014 one-off, now removed from that block); 1 Jun rule-based from 2017; new year blocks 2015-2026. 279 weekday holidays added over 1901-2099, none removed | absent. `Indonesia.java:117` ends at 2009 | absent. `indonesia.py:71,176` ends at 2014 |
| Italy (settlement) | `italy.cpp:68`, #2836 | 4 October (St Francis) from 2026. First weekday effect 2027-10-04 | absent, `Italy.java:124` | absent, `italy.py:47` |
| Italy (exchange) | `italy.hpp:78` | no rule change. Enumerator deprecated, "use TARGET" | `Italy.Market.Exchange` not deprecated | `ItalyMarket.Exchange` not deprecated |
| Saudi Arabia | `saudiarabia.cpp:54,95,162`, #2688 | Eid tables become explicit (first, last) windows instead of Eid-1..Eid+4. Adha extended 2023-2029. Founding Day 22 Feb from 2022, moved to Sunday 23 or 24 Feb when 22 Feb is Fri/Sat | absent and older still, see section 3 | absent, `saudi_arabia.py:33,64,107` still uses anchors and -1/+4 |
| Singapore | `singapore.cpp:252`, #2687 | adds 2027: 8 Feb, 10 Mar, 17 May, 20 May, 28 Oct | absent. `Singapore.java:97` ends at 2009 | absent. `singapore.py:198` ends at 2026 |
| South Africa | `southafrica.cpp:77`, #2697 | election day 4 Nov 2026 (other election days only regrouped) | absent, `SouthAfrica.java:92` | absent, `south_africa.py:67` |

Saudi Arabia date-by-date (static Fri/Sat weekend excluded), v1.43 -> v1.44.1:
- 2012 +31 Oct; 2013 +6 Aug, +13 Oct; 2014 +3 Aug, +9 Oct; 2015 +22 Sep, **-16 Jul, -28 Sep**; 2022 +22 Feb
- 2023 +22 Feb, +17-19 Apr, +25-29 Jun; 2024 +22 Feb, +4, 7, 8 Apr, +16-20 Jun
- 2025 +23 Feb, +27 Mar, +5, 8, 9, 10 Jun, **-3 Apr**; 2026 +22 Feb, +17, 18 Mar, +24-28 May, **-24 Mar**
- 2027 +22 Feb, +7 Mar, +16-20 May; 2028 +22 Feb, +2 Mar, +3, 4, 7, 8, 9 May; 2029 +12, 22 Feb, +22-26 Apr
- from 2030, Founding Day only.

Indonesia per year, copy the blocks from `indonesia.cpp:281-586`; note 2020-12-31 is labelled "Ied ul-Fitr" upstream (comment slip, the date is what counts).

### 2.2 New calendars (missing in both ports)

- **Malaysia** (#2704): `malaysia.hpp/.cpp`. Market `KLSE` (default). Western weekend. Rules: 1 Jan, 1 Feb, 1 May, 31 Aug, 16 Sep (from 2010), 25 Dec. Table of 204 dates, 2015-2027, looked up by binary search.
- **Philippines** (#2789): `philippines.hpp/.cpp`. Market `PSE`, name "Philippine stock exchange". Rules: 1 Jan, Maundy Thursday, Good Friday, 9 Apr, 1 May, 12 Jun, 21 Aug (from 2004), last Monday of August, 1 Nov, 30 Nov, 8 Dec (from 2018), 25, 30, 31 Dec. Table of 53 dates, 2020-2027, plus 3 withdrawn dates (2021-12-31, 2023-11-30, 2024-08-21) that are checked before the rules and return business day.
- Both tables were checked and are sorted. A hash set is safe in either port.
- `grep` finds no Malaysia or Philippines calendar class in either port.

### 2.3 Period comparison (#2830), `ql/time/period.cpp:269-274`

`daysMinMax` returned (28n, 31n) and (365n, 366n) for negative n, so min and max were swapped and some undecidable comparisons were decided. Now swapped for n < 0. Both ports have the old behaviour:
- Java: `J/time/Period.java` `getMinDays()` (:667, :669) and `getMaxDays()` (:697), used by `lt()`.
- Python: `P/time/period.py:257-266`.
Example: `-1M < -29D` is decided as true today, v1.44.1 throws "undecidable". `references/time/period.json` has 6 comparison cases, none negative, so nothing detects this.
Java also gives sub-day units a (0, >=1) day range, where C++ throws "unknown time unit". Existing divergence, left alone upstream.

### 2.4 yearFractionToDate (#2818), `ql/time/daycounters/yearfractiontodate.cpp`

- Search bias 100 eps -> 500 eps, held in a separate `compT`; the final `close_enough` now uses the original `t`.
- New free function `roundToDayStart(Date)`. In the default build it returns its argument.
- Under `QL_HIGH_RESOLUTION_DATE` only: the five linear Act/N counters return an intraday date.
- Java: `J/daycounters/DayCounter.java:207-246` has the v1.43 form. Python: `P/daycounters/year_fraction_to_date.py:34-70` has the v1.43 form.
- **Java has a second, different copy** at `J/termstructures/volatilities/equityfx/FixedLocalVolSurface.java:183-219` that compares against the unbiased `tIn`. In simulation it fails the C++ rounding test at offset 0.5 for Actual/360, with and without last day. It should be deleted in favour of the `DayCounter` one.
- Simulation of both algorithms over 7 day counters and 280,000 random cases found no difference between v1.43 and v1.44.1 at day resolution. Expect no reference to move.
- Decision needed: Java `Date` carries intraday time at run time, C++ only under the macro. The harness builds the default configuration, so keep `yearFractionToDate` day-resolved and make `roundToDayStart` really round only when the date has a time of day. `testYearFractionToDateForLinearDayCounter` is compiled out of the default C++ build.

## 3. Existing defect: Java calendars that do not match C++ v1.43

Counts are weekday holidays missing from / extra in Java, 1901-2099.

| Java class (line of isBusinessDay) | market | missing / extra | what is wrong, recent examples |
|---|---|---|---|
| HongKong :111 | HKEx | 138 / 259 | no year data after 2008; Ching Ming fixed at 5 Apr every year; "moved to Monday" rules C++ does not have. Misses 2024-02-12, wrongly closes 2024-04-05 |
| Taiwan :103 | TSEC | 194 / 0 | no year data after 2008 |
| Turkey :89 | - | 336 / 5 | no 1 May or 15 Jul (2017), no data after 2008 |
| Singapore :97 | SGX | 124 / 0 | no data after 2009, no Monday substitution |
| Indonesia :117 | BEJ | 59 / 11 | no data after 2009; the 2008 block is duplicated under 2007; `IDX` enumerator missing, default is `BEJ` (C++ `IDX`) |
| SaudiArabia :99 | Tadawul | 6085 / 35 | weekend is still Thu+Fri for every date (C++: Fri+Sat from 2013-06-29); Eid only 2004-2005 |
| Canada :131, :173 | Settlement, TSX | 107 / 199 and 28 / 199 | closes on Easter Monday every year; no Truth and Reconciliation Day (Settlement, 2021); New Year Saturday not moved |
| UnitedKingdom :148, :190, :232 | all three | 7 / 4 each | 2020 and 2022 moved bank holidays, 2012-06-04, 2022-06-03, 2022-09-19, 2023-05-08 |
| UnitedStates :346 | NYSE | 181 / 120 | recent: 2012-10-29, 2012-10-30, 2018-12-05, 2025-01-09; pre-1971 rules |
| UnitedStates (GovernmentBondImpl) | GovernmentBond | 131 / 331 | closes on Good Friday even when it falls on day 1-7 (2015, 2021, 2023, 2026-04-03); closes on Friday 10 Nov; misses 2004-06-11, 2012-10-30, 2018-12-05 |
| UnitedStates (SofrImpl) | SOFR | 131 / 307 | inherits the above; recent extra 2017-11-10 and 2023-11-10 |
| UnitedStates (NercImpl) | NERC | 51 / 51 | Memorial Day before 1971 |
| Brazil :179 | Exchange | 564 / 0 | 7 Sep, 12 Oct, 2 Nov, 15 Nov left out on purpose by a source comment |
| Sweden :90 | - | 93 / 120 | no National Day 6 Jun; still closes Whit Monday; Midsummer Eve window 18-24 instead of 19-25 |
| Finland :83 | - | 28 / 28 | Midsummer Eve window |
| Norway :83 | - | 71 / 0 | 24 Dec from 2002 |
| Hungary :81 | - | 83 / 0 | Good Friday from 2017 |
| CzechRepublic :109 | PSE | 84 / 0 | Good Friday from 2016; `name()` also differs |
| Ukraine :98 | USE | 61 / 0 | 14 Oct from 2015 |
| Iceland :105 | ICEX | 0 / 56 | New Year moved to Monday |
| SouthAfrica :92, :70-74 | - | 6 / 3 | misses 2004-04-14, 2016-08-03, 2021-11-01, 2022-12-27, 2023-12-15, 2024-05-29; wrongly closes 1999-12-31, 2000-01-03, 2008-05-02; one-offs live in the shared added-holidays set, so `resetAddedAndRemovedHolidays()` deletes them |

Matching C++ v1.43 (47 markets): Argentina, Australia x2, Austria x2, Botswana, Brazil settlement, Chile, China x2, Croatia, Denmark, France x2, Germany x5, India, Italy x2, Japan (2020-2030 only), Malta, Mexico, Montenegro, New Zealand x2, North Macedonia, Poland x2, Romania x2, Russia x2, Serbia, Slovakia, Slovenia, South Korea x2, Switzerland, TARGET, Thailand, US settlement, LiborImpact and FederalReserve, Uzbekistan (2020-2030 only).

Why the suite is green:
- `migration-harness/references/time/calendars/all.json` holds 53 cases. Only the keys used by `JT/calendars/NewV143CalendarsTest.java` and `CalendarMarketsReferenceTest.java` are read (20 keys: Australia, Germany, Poland, Israel and the seven v1.43 calendars). The JSON already contains the right answers for Hong Kong, Canada, Taiwan and the rest; nobody compares them.
- `docs/migration/v1.43-progress.md:56-57` says the probe "now closes that gap". It does not.
- One ported C++ test had its expected list shortened. C++ `testUSGovernmentBondMarket` expects 2004-06-11 (Reagan's funeral) at v1.43 and v1.44.1. Java `UnitedStatesCalendarTest.testUSGovernmentBondMarket` (:66) delegates to `testUnitedStatesGBondYear2004` (:329), whose list leaves that date out, so it passes on the wrong calendar.
- The new C++ tests will not catch the rest. Evaluating their literal assertions against today's Java rules, only testItaly, testHongKong (15 of 37), testIndonesiaCalendar (17 of 36), testTaiwanCalendar (18 of 30), testTurkeyCalendar (15 of 31), testSwedenCalendar, testUkraineCalendar and testSaudiArabiaFoundingDayAndEidHolidays (9 of 19) fail. Canada, Hungary, Norway, Finland, Iceland, Czech Republic, Singapore, South Africa pass while wrong.
- Fix: copy the Python probe `migration-harness/cpp/probes/v143_time_calmarkets/probe.cpp` (every market, 1901-2099) into the Java harness, add the single-market calendars to it, and assert every key.

Legacy Java tests that pin the wrong lists for 2004-2012 and must be corrected with the rules: Brazil (Bovespa), Canada, Finland, HongKong, Iceland, Indonesia, Norway, SaudiArabia, Singapore, Sweden, Taiwan, Turkey, and UnitedStates (GBond 2004, 2006, 2007, 2010) `*CalendarTest.java`. Derived from the dates that differ, not from a run.

Reach inside the Java library: Cdor, CADLibor, CADLiborON, Corra, SEKLibor, Swestr, Nibor, TRLibor, Pribor, Jibar, Zaronia, Sonia, GBPLibor, DailyTenorGBPLibor, Libor, DailyTenorLibor, EURLibor, FedFunds, Sofr, BMAIndex. 19 test classes use the GovernmentBond market besides the calendar test itself.

Two index calendars are also wrong (seen in passing): `J/indexes/ibor/FedFunds.java:49` uses GOVERNMENTBOND, C++ `fedfunds.cpp:30` FederalReserve; `J/indexes/BMAIndex.java:70` uses NYSE, C++ `bmaindex.cpp:48` GovernmentBond. Python has both right.

## 4. Adjacent, seen while reading (other slices may own these)

- `PeriodParser::parse` (v1.44.1 commit fd8139934): rejects strings longer than 50 characters and strings with no unit letter. Python `P/time/period_parser.py:62` already rejects a missing unit, has no length limit. Java `J/time/PeriodParser.java` has no limit and also cannot parse composites such as "1Y6M" (`Integer.parseInt("1Y6")`), which C++ v1.43 already could. No Java test references the class.
- `SavedSettings` (`ql/settings.cpp`): now stores the raw date, so an unset evaluation date stays unset after restore. Python `P/patterns/observable_settings.py:169` deliberately reproduces the old anchoring. Java `J/Settings.java` `DateProxy.value()` assigns today's date on first read, so an unset date is pinned after one read, and there is no `resetEvaluationDate`. The new test `testEvaluationDateHandling` needs both.

## 5. Test-suite counts, v1.43 -> v1.44.1

BOOST test-case macros: **1332 -> 1564**. Added **236**, removed **4**, net +232. 49 files gain cases and 4 of those also lose one. Files 186 -> 191 (new: copulas, extendedblackvariancesurface, mtmcrosscurrencybasisswap, overnightindexedfundingratehelper, roughhestonmodel). `BOOST_AUTO_TEST_CASE` 1561 and `BOOST_AUTO_TEST_CASE_TEMPLATE` 3 at v1.44.1; a template case counts once.
One added case is compiled out by default: `testYearFractionToDateForLinearDayCounter` (`QL_HIGH_RESOLUTION_DATE`). So 235 added cases run in a default build.

Removed, with successor. No case keeps its body under a new name (similarity check at 0.6), so none is counted as a rename:
- `testPerturbative` (barrieroption) -> split into testPerturbativeOrder0, Order1, Order2Fast, Order2FullResolution
- `testItalyExchange` (calendars) -> replaced by `testItaly` (settlement lists, one exchange check)
- `testTermVolatilityStripping1ON` (optionletstripper, commit f82294bcd) -> superseded by the SofrPaymentLag cases
- `testZeroTermStructureWithNominalCurve` (inflation, commit 5c43195b6) -> gone with the deprecated helper constructor

97 existing cases in 28 files have a body change beyond ext/std/const/comment edits; 29 of those are in calendars.cpp. In calendars.cpp the expected lists are now compared in both directions by `checkHolidays` (calculated but not expected, expected but not calculated).

Time files: calendars 45 -> 81 (+37, -1), daycounters 21 -> 22 (+1; `testYearFraction2DateRounding` now uses `Actual360(true)`), dates 14 -> 15 (+todaysDate), period 8 -> 9 (+testNegativePeriodComparison), settings 1 -> 2, schedule.cpp unchanged at 28.

### Name match in the ports (names only, says nothing about quality)

- v1.43 cases with a same-named test: Java 1286 of 1332, Python 27 of 1332. Python has about 7,200 test functions, organised by probe reference instead. If "every C++ test gets an equivalent in each port" is a release criterion, Python has no name-level trace of it and someone must define how equivalence is shown.
- Java calendars.cpp cases with no same-named test: testTelborCalendar, testNorthMacedoniaRamazanBajram, testNorthMacedoniaKurbanBajram, testUzbekistanRamazonHayit, testUzbekistanQurbonHayit, testIndia. The first five have reference-based cover for 2020-2030; `testIndia` has only the legacy IndiaCalendarTest, which I did not read.
- None of the 236 new cases exists in Python by name. Five generic names collide in Java (testSwitzerlandCalendar, testInverseCumulativeNormal, testBinomialDistribution, testPutCallParity, testCalibration); not checked for equivalence.

| file | v1.43 | v1.44.1 | added | removed | existing tests with a real body change | shared helper changed |
|---|---|---|---|---|---|---|
| americanoption.cpp | 26 | 32 | 6 | 0 | 1: testBaroneAdesiWhaleyNegativeRates |  |
| barrieroption.cpp | 12 | 15 | 4 | 1 | 0: none | yes |
| basisswapratehelpers.cpp | 4 | 24 | 20 | 0 | 0: none | yes |
| basketoption.cpp | 25 | 26 | 1 | 0 | 3: testOperatorSplittingSpreadEngine, testStrangSplittingSpreadEngineVsMathematica, testSpreadAndBasketBenchmarks |  |
| bermudanswaption.cpp | 6 | 6 | 0 | 0 | 1: testTreeEngineTimeSnapping |  |
| binaryoption.cpp | 2 | 3 | 1 | 0 | 0: none |  |
| blackformula.cpp | 10 | 15 | 5 | 0 | 0: none |  |
| bonds.cpp | 18 | 22 | 4 | 0 | 2: testZspread, testBasisPointValue | yes |
| calendars.cpp | 45 | 81 | 37 | 1 | 29: testUSSettlement, testUSGovernmentBondMarket, testUSNewYorkStockExchange, testSOFR, testUSFederalReserveJuneteenth, testTARGET, testGermanyFrankfurt, testGermanyEurex, testGermanyXetra, testUKSettlement, testUKExchange, testUKMetals, testRussia, testBrazil, testDenmark, testSouthKoreanSettlement, testKoreaStockExchange, testChinaSSE, testChinaIB, testMexicoInaugurationDay, testBusinessDaysBetween, testMalta, testMontenegro, testNorthMacedonia, testSerbia, testSlovenia, testCroatia, testUzbekistan, testIndia |  |
| callablebonds.cpp | 12 | 14 | 2 | 0 | 0: none |  |
| cashflows.cpp | 11 | 16 | 5 | 0 | 0: none |  |
| cms.cpp | 3 | 5 | 2 | 0 | 1: testCmsSwap |  |
| cms_normal.cpp | 3 | 3 | 0 | 0 | 1: testCmsSwap |  |
| commodityunitofmeasure.cpp | 1 | 2 | 1 | 0 | 0: none |  |
| convertiblebonds.cpp | 3 | 4 | 1 | 0 | 0: none |  |
| copulas.cpp (new file) | 0 | 3 | 3 | 0 | 0: none |  |
| crosscurrencyratehelpers.cpp | 19 | 30 | 11 | 0 | 2: testConstNotionalHelperCollateralOnFixedLeg, testConstNotionalHelperCollateralOnFloatingLeg | yes |
| dates.cpp | 14 | 15 | 1 | 0 | 0: none |  |
| daycounters.cpp | 21 | 22 | 1 | 0 | 1: testYearFraction2DateRounding | yes |
| defaultprobabilitycurves.cpp | 9 | 10 | 1 | 0 | 0: none | yes |
| digitaloption.cpp | 9 | 10 | 1 | 0 | 0: none |  |
| distributions.cpp | 9 | 21 | 12 | 0 | 2: testNormal, testInverseCumulativePoisson |  |
| europeanoption.cpp | 23 | 27 | 4 | 0 | 0: none |  |
| exchangerate.cpp | 5 | 5 | 0 | 0 | 3: testDirectLookup, testTriangulatedLookup, testSmartLookup |  |
| extendedblackvariancesurface.cpp (new file) | 0 | 1 | 1 | 0 | 0: none |  |
| fittedbonddiscountcurve.cpp | 5 | 5 | 0 | 0 | 1: testFlatExtrapolation |  |
| floatfloatswap.cpp | 4 | 6 | 2 | 0 | 0: none |  |
| functions.cpp | 7 | 9 | 2 | 0 | 1: testWeightedModifiedBesselFunctions |  |
| gaussianquadratures.cpp | 10 | 12 | 2 | 0 | 0: none |  |
| gsr.cpp | 4 | 13 | 9 | 0 | 2: testGsrModel, testGsrModelQuoteUpdate | yes |
| hestonmodel.cpp | 39 | 39 | 0 | 0 | 2: testKahlJaeckelCase, testAllIntegrationMethods |  |
| inflation.cpp | 27 | 28 | 2 | 1 | 8: testZeroTermStructure, testSeasonalityCorrection, testYYTermStructure, testUsCpiLinearBootstrapAtMonthStart, testEuHicpFlatBootstrapAtMonthStart, testUkRpiFlatBootstrapAtMonthStart, testUsCpiLinearGlobalBootstrapAtMonthStart, testPillarCollisionWithDifferentMonthLengths | yes |
| inflationcapfloor.cpp | 3 | 4 | 1 | 0 | 3: testConsistency, testParity, testCachedValue | yes |
| inflationcapflooredcoupon.cpp | 2 | 2 | 0 | 0 | 2: testDecomposition, testInstrumentEquality | yes |
| inflationcpicapfloor.cpp | 2 | 2 | 0 | 0 | 2: cpicapfloorpricesurface, cpicapfloorpricer | yes |
| inflationcpiswap.cpp | 3 | 5 | 2 | 0 | 0: none | yes |
| inflationvolatility.cpp | 2 | 3 | 1 | 0 | 0: none |  |
| interestrates.cpp | 1 | 1 | 0 | 0 | 1: testConversions |  |
| interpolatedsmilesection.cpp | 5 | 8 | 3 | 0 | 0: none |  |
| markovfunctional.cpp | 7 | 7 | 0 | 0 | 2: testVanillaEngines, testBermudanSwaption |  |
| money.cpp | 4 | 4 | 0 | 0 | 2: testBaseCurrency, testAutomated |  |
| mtmcrosscurrencybasisswap.cpp (new file) | 0 | 15 | 15 | 0 | 0: none |  |
| multipleresetsswap.cpp | 4 | 8 | 4 | 0 | 0: none |  |
| observable.cpp | 7 | 8 | 1 | 0 | 0: none |  |
| optimizers.cpp | 6 | 10 | 4 | 0 | 0: none | yes |
| optionletstripper.cpp | 8 | 19 | 12 | 1 | 4: testFlatTermVolatilityStripping1, testTermVolatilityStripping1, testTermVolatilityStrippingNormalVol, testTermVolatilityStrippingShiftedLogNormalVol | yes |
| overnightindexedfundingratehelper.cpp (new file) | 0 | 3 | 3 | 0 | 0: none |  |
| overnightindexedswap.cpp | 21 | 25 | 4 | 0 | 2: testMakeOISDefaultSettlementDays, testSettlementDaysEffectiveDateConflict | yes |
| period.cpp | 8 | 9 | 1 | 0 | 0: none |  |
| piecewiseblackvariancesurface.cpp | 20 | 20 | 0 | 0 | 1: testSviSmileSection |  |
| piecewiseyieldcurve.cpp | 33 | 36 | 3 | 0 | 7: testLiborFixing, testJpyLibor, testBadPreviousCurve, testMultiCurveTwoPiecewiseYieldCurves, testMultiCurvePiecewiseYieldCurveAndSpreadedCurve, testDatedSwapHelpers, testSwapRateHelperWithCouponPricer | yes |
| riskneutraldensitycalculator.cpp | 10 | 14 | 4 | 0 | 0: none |  |
| roughhestonmodel.cpp (new file) | 0 | 24 | 24 | 0 | 0: none |  |
| settings.cpp | 1 | 2 | 1 | 0 | 0: none |  |
| shortratemodels.cpp | 8 | 9 | 1 | 0 | 0: none |  |
| sofrfutures.cpp | 3 | 6 | 3 | 0 | 0: none |  |
| swap.cpp | 11 | 15 | 4 | 0 | 3: testFixedTenorInferenceWithTerminationDate, testSettlementDaysEffectiveDateConflict, testSpotDateUsesFixingCalendar |  |
| swaption.cpp | 12 | 13 | 1 | 0 | 8: testBlackEngineCaching, testStrikeDependency, testSpreadDependency, testSpreadTreatment, testCachedValue, testVega, testImpliedVolatility, testImpliedVolatilityOis | yes |
| swaptionvolatilitycube.cpp | 15 | 17 | 2 | 0 | 0: none |  |
| zigguratgaussian.cpp | 1 | 2 | 1 | 0 | 0: none | yes |

Added test names per file:

- **americanoption.cpp** added: testBaroneAdesiWhaleyValuesAtNonPositiveRate, testJuValuesAtZeroRate, testBaroneAdesiWhaleyAndJuAtLowVolatility, testJuNotBelowExerciseValue, testBjerksundStenslandAtUnitBeta, testQdEnginesNotBelowExerciseValue
- **barrieroption.cpp** added: testPerturbativeOrder0, testPerturbativeOrder1, testPerturbativeOrder2Fast, testPerturbativeOrder2FullResolution; removed: testPerturbative
- **basisswapratehelpers.cpp** added: testIborIborBootstrapWithPaymentLag, testBasisSwapRateHelpersRejectNullIndexes, testIborIborIndexedCouponOverride, testOvernightIborDifferentPaymentFrequencies, testOvernightIborIndexedCouponOverride, testOvernightIborDateGenerationRule, testOvernightIborBootstrapWithLateLinkedDiscountCurve, testOvernightIborBaseCurveBootstrapWithoutDiscountCurve, testOvernightIborBaseCurveBootstrapWithDiscountCurve, testOvernightIborBootstrapWithPaymentLag, testOvernightIborStubIndexBootstrap, testIborIborStubIndexBootstrap, testOvernightIborAveragingAndTelescopicValueDates, testOvernightOvernightOtherCurveBootstrap, testOvernightOvernightBaseCurveBootstrap, testOvernightOvernightBootstrapWithLateLinkedDiscountCurve, testOvernightOvernightDateGenerationRule, testOvernightOvernightNoFrequency, testOvernightOvernightTelescopicValueDatesWithSimpleAveraging, testOvernightIborMarginOnIborLeg
- **basketoption.cpp** added: testGaussianCopulaSpreadEngineParityAcrossVols
- **binaryoption.cpp** added: testCashOrNothingLowVolatility
- **blackformula.cpp** added: testItmProbabilitiesWithZeroVolatility, testBachelierImpliedVolAtIntrinsic, testDeepInTheMoneyPricesNotBelowIntrinsic, testImpliedStdDevApproximationRSStaysFinite, testImpliedStdDevLiRSAtIntrinsic
- **bonds.cpp** added: testYieldInFinalCouponPeriod, testYieldInFinalCouponPeriodWithLateRedemption, testYieldWithLongFirstCoupon, testYieldWithLongFirstCouponAndQuasiPeriods
- **calendars.cpp** added: testUSLiborImpactCalendar, testUSNercCalendar, testGermanySettlementCalendar, testGermanyEuwaxCalendar, testItaly, testHongKong, testArgentinaCalendar, testIndonesiaCalendar, testTaiwanCalendar, testThailandCalendar, testTurkeyCalendar, testBotswanaCalendar, testCzechRepublicCalendar, testFinlandCalendar, testHungaryCalendar, testIcelandCalendar, testNorwayCalendar, testPolandCalendars, testSlovakiaCalendar, testSouthAfricaCalendar, testSwedenCalendar, testUkraineCalendar, testSingaporeCalendar, testAustriaCalendars, testFranceCalendars, testRomaniaCalendars, testAustraliaCalendars, testCanadaCalendars, testChileCalendar, testSwitzerlandCalendar, testSaudiArabiaFoundingDayAndEidHolidays, testMalaysia, testMalaysiaVariableHolidays, testMalaysiaFixedHolidaysOutsideTabulatedRange, testPhilippines, testPhilippinesTransferredHolidays, testPhilippinesFixedHolidaysOutsideTabulatedRange; removed: testItalyExchange
- **callablebonds.cpp** added: testUnexercisableCallability, testEffectiveDurationAndConvexity
- **cashflows.cpp** added: testInterpolatedIborStubCoupon, testIborStubInterpolationEndpointsAndRegularSchedule, testFinalAndLongIborStubCoupons, testIborStubCouponHistoricalFixingsAndRelinking, testIborStubCouponHasFixedUsesSelectedIndices
- **cms.cpp** added: testCmsMarketCalibration, testSabrCubeRecalibrationInitializesLazily
- **commodityunitofmeasure.cpp** added: testCommodityType
- **convertiblebonds.cpp** added: testDividendsSpanningSettlementDate
- **copulas.cpp** added: testFarlieGumbelMorgensternCopulaRng, testClaytonCopulaRng, testFrankCopulaRng
- **crosscurrencyratehelpers.cpp** added: testIndexedCouponOverrides, testMtMHelperMatchesStandaloneWithAsymmetricFxHolidays, testConstNotionalHelperFloatingLegConvention, testConstNotionalHelperIgnoresIndexFixingCalendar, testConstNotionalHelperFloatingPaymentFrequency, testPaymentLagDoesNotDelayNotionalExchanges, testBasisHelpersWithPaymentLagMatchUnderlyingSwaps, testResettingBasisSwapsWithInterpolatedStubIndex, testConstNotionalBasisSwapsWithInterpolatedStubIndex, testBasisSwapsWithQuoteLegStubIndex, testFixedVsFloatingSwapsWithFloatLegStubIndex
- **dates.cpp** added: todaysDate
- **daycounters.cpp** added: testYearFractionToDateForLinearDayCounter
- **defaultprobabilitycurves.cpp** added: testJumps
- **digitaloption.cpp** added: testCashAtHitOrNothingAmericanLowVolatility
- **distributions.cpp** added: testInverseCumulativeNormal, testMoroInverseCumulativeNormal, testMaddockNormalDistributions, testCumulativeNormal, testBinomialDistribution, testPoissonInvalidParameters, testInverseCumulativeStudent, testStudentDistribution, testBivariateCumulativeStudentInvalidParameters, testBivariateCumulativeStudentBoundaryContinuity, testCumulativeNormalTail, testCumulativeChiSquareDistribution
- **europeanoption.cpp** added: testFarOutOfTheMoneyBinomialEngines, testLargeDriftBinomialEngines, testBinomialGreeksWithCoincidentNodes, testFdEnginesWithNonStrikedPayoff
- **extendedblackvariancesurface.cpp** added: testVariancesAtNodes
- **floatfloatswap.cpp** added: testZeroBpsFairSpread, testExpiredSwapFairSpread
- **functions.cpp** added: testCumulativeGammaDistribution, testModifiedBesselFunctionsRegressionCases
- **gaussianquadratures.cpp** added: testLaguerreLargeOrder, testHighOrderWeightsStayFinite
- **gsr.cpp** added: testGsrIborSwaptionAgainstMonteCarlo, testGsrSofrSwaptionAgainstMonteCarlo, testGsrSofrPaymentLagSwaptionAgainstMonteCarlo, testGsrSofrObservationLagSwaptionAgainstMonteCarlo, testGsrSofrPaymentAndObservationLagSwaptionAgainstMonteCarlo, testSofrSwaptionObservationConventions, testSofrSwaptionObservationShiftNormalization, testOvernightIndexUnderlyingWithIborCoupons, testSofrSwaptionPaymentLag
- **inflation.cpp** added: testZeroBpsYoYInflationSwapFairRateAndSpread, testExpiredYoYInflationSwapFairRateAndSpread; removed: testZeroTermStructureWithNominalCurve
- **inflationcapfloor.cpp** added: testVolatilityQuoteObservability
- **inflationcpiswap.cpp** added: testZeroBpsFairRateAndSpread, testExpiredSwapFairRateAndSpread
- **inflationvolatility.cpp** added: testConstantVolatilityQuoteIsObserved
- **interpolatedsmilesection.cpp** added: testDigitalOptionPriceAtLargeStrikes, testDensityAtLargeStrikes, testDensityHonoursExplicitGap
- **mtmcrosscurrencybasisswap.cpp** added: testFairFxQuoteSpreadRepricesToZero, testRepricesToParOffHelperBootstrappedCurve, testFxResetObservationDatesAndProjection, testResetFixingStateUsesEvaluationDate, testFxResetCouponUpdates, testKnownFxResetBeforeAccrualStart, testResettableLegCashFlowsMatchLegResults, testSameDayResetUsesSpot, testFxSettlementAndNpvDateConsistency, testSeasonedResetPeriodNeedsExchangeRate, testSeasonedTriangulatedResetMatchesConstantNotional, testSeasonedEurUsdMarketExchangeRate, testSeasonedUsdJpyMarketExchangeRate, testSeasonedOvernightLegsMatchConstantNotional, testResetExchangePaymentDates
- **multipleresetsswap.cpp** added: testPaymentLagPreservedOnConversion, testRateHelperSwap, testMaturityOnHoliday, testRateHelperLastRelevantDate
- **observable.cpp** added: testDuplicateRegistration
- **optimizers.cpp** added: testHybridSimulatedAnnealingTemperatureTermination, testHybridSimulatedAnnealingIterationTermination, testHybridSimulatedAnnealingStationaryTermination, testCMAES
- **optionletstripper.cpp** added: testFlatTermVolatilityStripping1SofrPaymentLag, testTermVolatilityStripping1SofrPaymentLag, testFlatTermVolatilityStripping1IborPaymentLag, testTermVolatilityStripping1IborPaymentLag, testIborReferenceDateCompatibility, testTermVolatilityStripping2IborPaymentLag, testFlatTermVolatilityStripping2SofrPaymentLag, testTermVolatilityStripping2SofrPaymentLag, testTermVolatilityStripping2IborFrontStub, testOptionletStripper2RejectsEmptyIborCap, testOptionletStripper2ToleratesMismatchedReferenceDate, testOptionletStripper2AdjustsZeroBaseVolatility; removed: testTermVolatilityStripping1ON
- **overnightindexedfundingratehelper.cpp** added: testUsdCofStyleBootstrap, testLaggedCashFlowsAndDatedConstructor, testSameDayOvernightPillar
- **overnightindexedswap.cpp** added: testNonstandardSwapConversionPreservesObservationConventions, testRoundingPrecision, testSpotDateFromNonBusinessEvaluationDate, testSettlementCalendar
- **period.cpp** added: testNegativePeriodComparison
- **piecewiseyieldcurve.cpp** added: testGlobalBootstrapInitialGuessFn, testHelperDatesFromNonBusinessEvaluationDate, testBmaHelperSwap
- **riskneutraldensitycalculator.cpp** added: testSmileSectionRNDQuantileRange, testSmileSectionRNDLowVolFatWings, testSmileSectionRNDMartingale, testSmileSectionRNDLeftTailCdf
- **roughhestonmodel.cpp** added: testFractionalAdamsScheme, testRiemannLiouvilleIntegral, testRiemannLiouvilleWeightReuse, testWeightCacheInvalidation, testEquivalenceWithHestonModel, testIntegrationAlgorithmConsistency, testKnownReferenceValues, testPutCallParity, testMonotonicityAndBounds, testInputValidation, testShortMaturitySkewExplosion, testCalibration, testPadeRiccatiAsymptotics, testPadeTrivialContour, testPadeAgainstAdamsRiccati, testPadeAgainstAdamsPricing, testPadeHestonLimit, testPadeMonotonicityAndBounds, testPadeCalibration, testFractionalKernelApproximation, testLiftedAgainstAdamsRiccati, testLiftedHestonLimit, testLiftedAgainstAdamsPricing, testLiftedCalibration
- **settings.cpp** added: testEvaluationDateHandling
- **shortratemodels.cpp** added: testExtendedCoxIngersollRossUpdatesWhenTermStructureRelinks
- **sofrfutures.cpp** added: testCompoundedRateWithHolidayMaturity, testOvernightIndexFutureRateHelperNotification, testHelperFuture
- **swap.cpp** added: testSpotDateFromNonBusinessEvaluationDate, testSettlementCalendar, testZeroBpsFairRateAndSpread, testExpiredSwapFairRateAndSpread
- **swaption.cpp** added: testMakeSwaptionFixingDateNominal
- **swaptionvolatilitycube.cpp** added: testSabrNormalTwoPassUsesStrikeSpreadMoneyness, testSabrAtmCalibrationWithAsymmetricSmile
- **zigguratgaussian.cpp** added: testWedgeDrawIsAccepted

`inflationcpibond.cpp` is in no row above: no case added, removed or changed, only a shared helper changed.

## 6. References that will move

- Java: `migration-harness/references/time/calendars/all.json` for hong_kong, indonesia, italy, singapore, south_africa (add malaysia, philippines, saudi_arabia). No Java test reads those keys today. New full-range reference to be added.
- Python: `references/time/calendars/all.json` (hong_kong, indonesia, italy, saudi_arabia, singapore, south_africa) and `references/v143/time/calmarkets.json` (hong_kong_hkex, indonesia_bej/jsx/idx, italy_settlement, saudi_arabia_tadawul, singapore_sgx). South Africa is not in calmarkets, so it is only covered for 2020-2030.
- `references/time/period.json` and `parsers.json`: new cases only.
- Pricing references: none expected from the upstream delta (the Jibar fixture matures 2026-09-15, before the new South African holiday). Correcting the Java calendars in section 3 can move Java tests that use the affected markets or indexes.

## 7. Not checked

- No C++ v1.44.1 build or probe output; the v1.44.1 holiday sets come from the static translation.
- Israel was not compared (its Java test covers 2020-2030 for all four markets). Japan and Uzbekistan were compared for 2020-2030 only; the Java Japan rules were also read against C++ by eye.
- Python calendars outside the six changed ones were not re-run; I relied on the existing calmarkets reference and its test.
- Holidays that fall on a weekend are not part of any comparison above.
- Which Java tests actually break after the calendar fixes needs a suite run.
- Body changes and new cases outside the time files were counted, not analysed. PR numbers come from merge titles in the local history; none was looked up online.
