# verify-g1: adversarial check of a-cashflows-instruments, b-curves-fx, c-engines

Method: C++ v1.43 and v1.44.1 were normalised (comments, includes, ext/std noise removed) and diffed per file; port sources were
opened at the cited lines. Static reading only: no build, test or probe was run. "Reference moves" are predictions, except where noted.
J = jquantlib main sources, P = pquantlib sources.

Result: 83 items. 76 confirmed, 7 corrected, 0 refuted, 0 unverified. 4 items missed by the analysts.

## Corrected
- a-1 (npv, duration, convexity, bps from yield): npv is already stepwise in both ports, so npv does not move for Simple, Compounded and
  Continuous. Duration, convexity and bps do. Size nearer M than L (about four functions per port, plus Java legacy overloads).
  C++ bps(yield) skips non-coupon flows without advancing lastDate and has no ex-coupon check: copy that.
- a-11 (zero-BPS guards): in Java the guard alone is not enough. fairRate stays NULL_REAL (Double.MAX_VALUE) and the accessor only checks
  isNaN, so it would return 1.8e308. Do it with a-12.
- a-17 (Python OIS conventions): averaging already exists on the OvernightLeg builder (overnight_indexed_coupon.py, with_averaging_method).
  Lookback, lockout, observation shift, telescopic dates and rounding are really missing.
- b-5 (basis helpers on real swaps): only the MtM helper takes its quote from the swap. The const-notional helper still uses the leg formula and
  only exposes swap(). MtM is the large part and needs b-2; const-notional is small to medium.
- b-8 (overnight-overnight helper): Python averaging exists on the builder; only the overnight_leg facade lacks it.
- b-10 (deposit, FRA, BMA dates): C++ DepositRateHelper also stopped calling index.valueDate and advances on the fixing calendar. Python must
  replace value_date(ref), not only drop the pre-adjustment, or Libor-type indexes with a joint calendar differ on ordinary days.
- c-21 (SmileSectionRNDCalculator): claim right, size M (one self-contained class per port, about 150 C++ lines). Risk stays high.
  Same work is listed in slice d; it needs the SmileSection gap floors from slice d first.

## Side notes that are wrong in the inventories
- c-engines D6: Java LeisenReimer (:50) and Joshi4 (:45) do check that the strike is positive. Nothing to do there.
- b-curves-fx line 247: Python IborLeg already has with_indexed_coupons and with_at_par_coupons (P/cashflows/ibor_coupon.py:347, :358).
  Only Java lacks the per-leg flag. The stub selection is missing in both.

## High-risk and L items, evidence
- c-12: J/pricingengines/vanilla/JuQuadraticApproximationEngine.java delta and gamma use d1_Sk not d1_S, an extra phi on the leading gamma term,
  lambda*(1-lambda) instead of lambda*(lambda-1), and no delta=phi, gamma=0 in the exercise region. v1.43 C++ is right. testJu checks NPV only.
- c-20: compoundedRate is absent in both ports; Java also carries the OIS in args.ois, not args.swap; Python overnight coupon has no observation
  shift. L is right.
- c-31: test-case macros counted at both tags: about 43 new cases over 14 files (gsr 4 to 13, americanoption 26 to 32). L is right.
- a-15, b-2, b-6: classes or behaviour absent in both ports; L is right.

## Missed
1. MakeOIS automatic fair rate ignored averaging, lookback, lockout and observation shift in v1.43 (makeois.cpp:137-144); v1.44.1 passes them.
   Java already passes them. Python rejects them today. In pquantlib v143/inst/makeswaps.json the four cases ois_averaging_simple, ois_lookback_days,
   ois_lockout_days and ois_observation_shift hold fixed_rate equal to ois_base (0.030039805890823564) with npv not zero: they will move.
2. Java MakeOIS builds both schedules with the payment adjustment (Following), C++ uses ModifiedFollowing schedule conventions. Also one rule,
   frequency and end-of-month flag for both legs, no maturity end-of-month roll, no engine attached without a discount curve. Listed in a-D4, no item.
3. Java static CashFlows npv from yield ignores ex-coupon flows (CashFlows.java:310). Listed in a-D8, no item. Do it with a-1.
4. Java GlobalBootstrap ignores validCurve and always re-seeds; C++ reuses the previous solution when valid. Do it with b-18.

## Unread or not proved
- The size of the Java Ju and binomial greeks errors was not measured.
- Whether each reference case lands in a changed branch was not checked, except for the four MakeOIS cases above.
- b-14: whether the ports send the same future-helper notifications as C++ was not checked; only the accessors were.
- For the refactor-only files, only the normalised diff was read.
