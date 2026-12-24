# g-release — release readiness for Maven Central (Java) and PyPI (Python)

Checked 2026-12-24 on jquantlib `68590c55` and pquantlib `0dba816`, both branch `migration/v1.43`. Read-only. Nothing was built or run.
J = /Users/josemoya/Projects/IdeaProjects/jquantlib, P = /Users/josemoya/Projects/PycharmProjects/pquantlib.
"Green" figures below are recorded results from earlier runs, not runs made for this inventory.

## 1. What CI enforces today

| | Java | Python |
|---|---|---|
| Workflow | `.github/workflows/build.yml` | `.github/workflows/release.yml` only |
| Triggers | push to main, PR to main (`:3-7`) | tag `v*`, manual dispatch (`:8-18`) |
| Runs tests | yes, default suite, ubuntu, JDK 25 (`:32-36`) | NO. No pytest, pyright, ruff, anywhere |
| Can migration/v1.43 trigger it by push | no | no |
| Publishes | no, manual from a workstation | yes, tag push goes straight to PyPI |

- A push to `migration/v1.43` cannot trigger either workflow. Only a PR to main (Java) or a manual dispatch could. No PR ref exists locally. GitHub run history was NOT queried.
- 57 Java and 246 Python commits are ahead of main and have no CI evidence. Both branches fast-forward from main.
- Linux risk is real: Java's first full hosted run needed fixes `88d7e915` (LOOSE missed by platform libm/FMA) and `01b0d8c0` (UTC date bug). The branch adds 23 Java test classes and 285 Python test files. 240 Python test files call `exact(`. Python has never been tested on Linux in CI.

### Not enforced
| Check | State |
|---|---|
| Coverage gate | not in CI. `check_coverage.py` in BOTH repos only prints; unflagged gaps never set a failing exit code, so wiring it in as is would pass. Needs the submodule, which CI checkout does not fetch |
| Probe determinism / reference reproducibility | not in CI. Python has `check_probe_determinism.sh`, `check_probe_registration.py`, orphan guard. Java has only `verify-harness.sh`; its `generate-references.sh` has no orphan guard |
| Skips | nothing fails the build when skip count rises |
| Slow tests (Java) | gated off by default, never run by CI |
| Type check / lint (Python) | local convention only |
| Showcase tests (Python, 17 test functions) | outside root pytest and pyright scope (`P/pyproject.toml:39-48,107-112`) |
| Clean-room install | manual prose only in both RELEASING.md; no script |
| Tag equals package version | not checked |
| Stale references after re-pin | Java: 210/210 JSONs carry `cpp_version: 1.43` but no test asserts it. Python: 12 of 229 carry a version (11 say 1.43, `cluster/ws3fd1.json` says 1.42.1) |

### Python workflow hazards
1. `publish-pypi` needs only `build` (`release.yml:57-59`). An untested commit can be published by a tag.
2. `skip-existing: true` on both indexes (`:55,:71`). A tag pushed without the version bump gives a green job and publishes nothing. A second TestPyPI dry run at the same version silently keeps the OLD file. Use `1.44.1rcN` for dry runs.
3. Dispatch with `target: pypi` publishes from any branch.

## 2. Skipped, ignored, xfailed

### Java — last recorded local run 2026-08-06: 3850 tests, 0 failures, 0 errors, 21 skipped
| Count | Reason given | Verdict |
|---|---|---|
| 19 | `-Dql.slowTests` / `-Dql.fastTests`, "mirrors C++ if_speed" | reason expired. v1.42.1 had 65 `if_speed(` uses; v1.43 and v1.44.1 have none on tests, and `quantlibglobalfixture.cpp` says speed selection "is no longer supported". C++ runs all of these |
| 1 | `PiecewiseYieldCurveTest.testBadPreviousCurve:1612`, needs `-Dql.atParCoupons=true` "since Java has no runtime at-par switch" | stale. `IborCoupon.java:205,252` has the switch, default true. `CashFlowsTest:322` already uses it |
| 1 | `AndreasenHugeVolatilityInterplTest.testFlatVolCalibration:1036` @Ignore, residual 2e-9..3e-8 vs 1e-10 | genuine open defect |

The 19: AndreasenHuge 7, MarketModelTest 6, MarkovFunctional 3, HestonSLV 1, MarketModelCms 1, Smm 1.
Not in the 21: `BermudanTreeDiagJavaProbe` (diagnostic, name not matched by Surefire) and `TestSamples.testPendingSamples` (jquantlib-samples, bare @Ignore; `AllSamples.runPendingSamples` runs the COMPLETE list by mistake, `AllSamples.java:54-56`).
Reduced rigour, not skipped: market-model tests default to 127 paths where C++ uses 32767 (`MarketModelTestSetup.java:244`, `SmmTest.java:164`, `MarketModelCmsTest.java:179`).

### Python — recorded: 16316 collected under pquantlib/tests, 1 known failure
- The quoted 16316 is `pquantlib/tests` only. The pytest cache also lists 226 tests in helpers (137), samples (47), contrib (42). No recorded result for those was found.
- 1 FAILURE: `test_american_approximation_engine[ju_call_one_day]`. The test's docstring blames `math.erf` delegation; `v1.43-pending.md` A1 blames `_M_SQRT_2` plus FMA contraction. The two explanations differ. Must be settled before "all green".
- 2 skips: `test_legs.py:1115` (Black Ibor in-arrears timing adjustment not ported), `:1128` (Hull-White convexity in the arithmetic overnight pricer not ported).
- 3 skips: pending samples `bonds`, `replication`, `cox_ross_with_hull_white`. ALL THREE stated blockers are stale (the classes now exist; whether the samples can be completed was not tried): `bond_helper.py:90` implements `implied_quote`, `FixedRateBondHelper` is at `:116`, `composite_instrument.py:28`, `extended_binomial_tree.py:143`, `hull_white_process.py:45` exist.
- 8 strict xfails: `test_levenberg_marquardt_cpp_parity.py:150` (6 cases), `:166`, `:182`. LevenbergMarquardt is a SciPy delegation. The file itself calls `:166` a one-line fix.
- `slow` marker says "skipped unless --run-slow" but no such option exists, so slow tests always run. Description is wrong, behaviour is safe.

## 3. Version changes for 1.44.1

Java, the three synced places: `jquantlib/pom.xml:22`, `pom.xml:42`, `jquantlib-showcase/pom.xml:32`.
Also: `jquantlib/pom.xml:16,26` (description at :26 is PUBLISHED on Central and says v1.42.1), `pom.xml:35`, showcase `pom.xml:30`, `templates/index.html:13`, `templates/fragments/common.html:52`, showcase README:5, README badges and install snippet, RELEASING.md, `migration-harness/setup.sh` (v1.43), harness README.
Scheme: `1.44.1` fits `<C++ release>[.<port revision>]`. The progress doc's "1.43.0" target is superseded.

Python: `pquantlib/pyproject.toml:3`, and :4 (published description), `uv.lock` (pquantlib entry), `pquantlib/README.md` (this is the PyPI page: v1.42.1, commit 099987f0, "4000+ tests"), root `pyproject.toml:4`, `pquantlib/src/pquantlib/__init__.py:1`, showcase `app.py:19,26`, `ui.py:58`, README:4, RELEASING.md:7, `build-cpp.sh`, harness README:10,21,25. `__version__` comes from metadata, no edit needed.
Four Python tests assert `"1.43"` and will fail on regeneration: `test_abcd_error_formula.py:67`, `test_reference_reader.py:22`, `test_gaussian1d_date_helper.py:82`, `test_bootstrap_helper_sorter.py:96`.
Submodule pin in both: `6b57206e` -> `3d3fd3babb3c629e03b6f5dce71cc2907fbf723b`.
v1.44.1 contains the ziggurat fix `a6e82a92b`, so the recorded "decision A" re-baseline becomes due.
Upstream removed CMake options `QL_USE_STD_ANY` / `QL_USE_STD_OPTIONAL`; the harness scripts read here do not set them.

## 4. What is published

- Maven Central: `cc.sosonline.jquantlib:jquantlib` only. Manual `mvn -pl jquantlib -Prelease deploy`, GPG-signed, `autoPublish=false`, then a manual Publish click. The flattened 1.42.1.1 POM has one dependency, slf4j-api. `deploy` runs the default suite, so not the 21 skips. `failOnError=false` on javadoc can hide a missing javadoc jar until the Portal rejects it.
- PyPI: `pquantlib` only, via OIDC trusted publishing. contrib, helpers, samples and showcase have pyprojects but no publish path.
- Java has no git tag for 1.42.1 or 1.42.1.1, and the runbook has no tag step. Python has `v1.42.1`.

## 5. Dependencies and alerts

uv.lock chains, all from the `pquantlib-showcase` member through `streamlit`:
- gitpython, pillow: streamlit directly
- anyio: streamlit and starlette
- certifi, urllib3: streamlit -> requests

The PUBLISHED wheel depends on none of them. Its closure is numpy, scipy, mpmath, and OSV lists nothing for the locked versions of those three.

OSV on 2026-12-24 (GitHub-reviewed advisories):
| Package | Locked | Advisories | Clears at |
|---|---|---|---|
| gitpython | 3.1.50 | 33 | 3.2.1, or drop it |
| pillow | 12.2.0 | 20 | 13.0.0 clears 19 |
| urllib3 | 2.7.0 | 3 | 2.8.0 |
| anyio | 4.13.0 | 2 | 4.14.2 |
| certifi | 2026.5.20 | 1 | 2026.10.18 |
| org.json:json (Java, test scope) | 20260522 | 1, GHSA-ghc9-756g-vrcv / CVE-2026-59171, moderate | 20260719 |

- The handoff figure of 25 alerts is out of date.
- The open dependabot branch (pillow 12.3.0) is not enough.
- streamlit 1.58.0 caps `pillow<13`. First release allowing 13 is 1.66.1. streamlit dropped gitpython at 1.61.0.
- Minimal upgrade: raise `pquantlib-showcase/pyproject.toml:11` to `streamlit>=1.66.1`, then relock streamlit, pillow, anyio, certifi, urllib3. gitpython, gitdb and smmap should then leave the lock. Run the showcase tests by hand.
- One Pillow advisory has no fix: GHSA-rr9w-vmjp-9cg9 / CVE-2026-137940, moderate, published 2026-12-22, last affected 13.0.0. Zero alerts is not reachable today without a dismissal or removing the showcase from the lock.
- org.json is used by 168 test files and no main source, and is absent from the published POM. Edit `jquantlib/pom.xml:78`.
- mpmath is a declared runtime dependency that nothing in src or tests imports.

## 6. Stale statements

J/CLAUDE.md: pin v1.42.1 (:15,17); phase 1 and branch `migration/phase1-finish-stubs` (Current state, resume step 1); "61 packages", Phase 2 "not designed yet"; harness as v1.42.1. It never mentions v1.43 or the resume doc.
P/CLAUDE.md: pin v1.42.1 (:9,25,27); "Branch: main, no active feature branches"; 4237 passed / 3 skipped; phase0-design as the spec to read first; Java sibling at `~/eclipse-workspace/jquantlib` (:5,:53), which the user's memory calls a stale non-repo copy; carve-out bullets saying MarketModels, inflation and credit are deferred, contradicted later in the same file.
J/README.md: v1.42.1 pin and badges; 3721 tests (recorded 3850); "Java 11" in the ground-truth table; "only main remains"; "next phase" list with items the same file says are done; sister project pin.
P/README.md: v1.42.1 pin; 4237 tests; `LICENSE` in the tree (file is LICENSE.TXT); claim that numerics delegate to mpmath (package README).
J/RELEASING.md: plugin shown as 0.7.0, POM has 0.11.0; "Version 1.42.1 is a release"; example 1.43.0.
P/RELEASING.md: "the project doesn't exist on either index yet"; version 1.42.1.
Harness READMEs, both: v1.42.1; the Python one tells the reader to check out 099987f0, which would silently un-pin the oracle.
P/check_coverage.py:4 says v1.42.1.
v1.43-resume/pending/workplan: 25 alerts; ziggurat "in no released tag" (now in v1.44.1); target 1.43.0.

## 7. Suggested gate order before publishing
1. Re-pin, regenerate, port the v1.44.1 delta (other slices).
2. Settle `ju_call_one_day`, the Java @Ignore and the Python skips/xfails: fix, or have the owner accept each in writing.
3. Run Java with `-Dql.slowTests=1 -Dql.fastTests=1 -Dql.atParCoupons=true`.
4. Add a Python CI workflow (pytest incl. showcase, pyright, ruff) and make publish depend on it. Let Java CI run on the migration branch.
5. Give both coverage scripts a failing exit code, then wire them in.
6. Dependency upgrades; owner decision on the unfixed Pillow advisory.
7. Version and doc changes, tag-equals-version check, TestPyPI rc, scripted clean-room install for both.
8. Owner's go-ahead, then publish.

## Unchecked
- GitHub Actions run history, open PRs, live Dependabot alerts, GitHub environments and reviewers, trusted-publisher setup, and live PyPI / Central pages for these projects. They need requests naming the user's project, and `gh` needs an account switch that changes machine state.
- No suite, type check, lint, build or probe was run.
- Transitive dependencies of the Java showcase (Spring Boot 4.0.6 BOM). OSV had nothing for `spring-boot` itself.
- Whether the 19 gated Java tests pass, and how long they take.
