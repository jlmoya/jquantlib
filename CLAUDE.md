# Claude Code bootstrap — JQuantLib migration

## What this repo is

JQuantLib is a Java port of the C++ [QuantLib](https://github.com/lballabio/QuantLib) quantitative finance library. The Java port began ~2007, stalled ~2021, and is being revived as a multi-phase C++ → Java migration.

## Read this first, every session

**`docs/migration/v1.44-plan.md`** is the current plan: goal, phases, open decisions and a status section. The per-area findings behind it are in `docs/migration/v1.44-analysis/`.

`docs/migration/phase1-design.md` still defines how work is executed (sections 4 workflow, 6 git, 7 quality gates). Its goals and phase list are finished history. Everything named `phase1-*` to `phase3*` and `v1.43-*` is history too.

## Ground-truth principle

**C++ QuantLib v1.44.1 is source of truth.** The existing Java code is starting material, not a design to preserve. Where Java diverges from v1.44.1 (signatures, implementations, constants, behavior), Java updates to match C++.

Target: `v1.44.1` @ `3d3fd3babb3c629e03b6f5dce71cc2907fbf723b` (2026-12-17). The harness submodule points to it; check with `git submodule status`.

## Current state

- **Work:** finishing v1.44.1, together with the Python port at `/Users/josemoya/Projects/PycharmProjects/pquantlib`.
- **Branch:** `migration/v1.44` in both repos.
- **Published:** `cc.sosonline.jquantlib:jquantlib:1.42.1.1`. v1.43 was never released.
- **Goal:** release 1.44.1 to Maven Central and PyPI, only when everything in the plan's "What green means" holds.
- **Coverage gate:** `migration-harness/check_coverage.py` compares class names only: 0 unflagged does not mean every method is implemented. `migration-harness/check_test_cases.py` compares the test cases of C++'s test suite with the tests here.

## Operational rules (binding)

- **Push direct to `main` per layer** (fast-forward, no squash). No PRs. Solo single-owner repo.
- **No `Co-authored-by: Claude` trailer.** `-s` Signed-off-by trailer yes. Unsigned commits (no GPG/SSH).
- **One stub (or cycle-batch) = one commit.** Every commit compiles and passes `mvn -pl jquantlib test`.
- **TDD + cross-validation.** Every stub fix has a test whose expected value came from running C++ v1.44.1 via `migration-harness/` probes. Never loosen tolerance to force green.
- **Tolerance tiers:** exact (bit-exact) / tight `1e-12` rel `1e-14` abs near zero / loose `1e-8` rel. Per-test exceptions require inline justification.
- **Divergence found mid-stub** → separate preceding `align(<package>): ...` commit, not folded into the stub commit.
- **API changes** to match v1.44.1 are automatic; no per-change approval needed.

## When to pause and ask the user

Default: autonomous work. Pause only for these triggers (full list in design §7.3):

| Trigger | Condition |
|---------|-----------|
| A2 | Tolerance looser than `1e-8` needed |
| A3 | Cross-validation suggests C++ v1.44.1 itself is wrong |
| Release | Publishing to Maven Central or PyPI: Jose confirms once, at phase 6 |
| Upstream | Anything sent to `lballabio/QuantLib` needs Jose's explicit yes first |

## Environment gotchas

- **`gh` account:** `jlmoya` owns the repo and must be the active account (`gh auth status`).
- **Remote URL is SSH** (`git@github.com:jlmoya/jquantlib.git`) — HTTPS prompts for interactive password in non-TTY shells.
- **Maven scoping:** prefer `mvn -pl jquantlib test` (inner `jquantlib` module), not `mvn test` at the repo root (pulls in `jquantlib-contrib`, `-helpers`, `-samples`).
- **C++ clone location:** `/Users/josemoya/Projects/GitProjects/QuantLib`. The `migration-harness/cpp/quantlib/` submodule is independent; don't conflate them.
- **Maven downloads go through a local Nexus** at `localhost:7910` (a Docker container). If it is down, builds that need a new artifact fail. Do not use `mvn -o`: the JUnit provider may not be cached.
- **`maven-central` branch on origin** is a release-staging branch — do not touch.

## Quick resume checklist for a fresh session

1. `git status`, `git branch --show-current` — confirm on `migration/v1.44`.
2. Read `docs/migration/v1.44-plan.md`: the status section says what is next.
3. Read the matching file in `docs/migration/v1.44-analysis/` before touching an area.
4. `mvn -pl jquantlib test` — confirm a known-green baseline before changing anything.
