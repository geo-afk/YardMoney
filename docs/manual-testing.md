# Native validation checklist — pilot 0.3.6

Use the [current verification summary](../README.md#testing-and-verification) and [testing setup](testing.md). The manual checks below are instructions, not a claim that every configuration passed.

Use a fresh test profile with fictional data. Instrumented tests use isolated databases; the manual steps alter your app's test records. Keep an encrypted backup if your installation already holds real data.

## Financial fixture

1. Set typical take-home pay to J$82,000, next payday seven days from today and opening cash to J$42,000. Typical pay must not increase Cash or count as received income.
2. Add a protected Savings account with J$126,000 opening balance. It must not increase the available pool.
3. Reserve a bill of J$12,000 due within the week, savings of J$8,000 with no due date, and debt of J$3,580 due on payday.
4. Verify available J$42,000, commitments J$23,580, safe-to-spend J$18,420 and daily guidance J$2,631.42 for seven days.
5. Pay J$6,000 of the bill from Cash. Cash and the unpaid reservation should both decrease by J$6,000; safe-to-spend should stay J$18,420.
6. Transfer the J$8,000 savings reservation to protected Savings. Its reserve should become zero and safe-to-spend stay J$18,420. A spendable destination must be rejected.
7. Record a separate J$100 expense with rapid double taps. Only one transaction should save. Overspending must remain recordable, with the resulting shortfall visible.
8. Link two refunds to an expense. Combined refunds must not exceed the expense; use the original budget group. Original deletion must be blocked while refunds remain.
9. In a separate clean allocation test, start with zero cash and record received J$82,000. Verify Needs J$41,000, Wants J$24,600, Savings J$16,400. Transfers must not increase income.
10. Try 60/25/20. Save must reject 105%; rebalance must preview exactly 100% before acceptance.

## Bills, goals and periods

- Create weekly, fortnightly and month-end recurring bills. Reopen repeatedly; no duplicate occurrences. Include February/leap years.
- Test due today, overdue, payday today, irregular planning, partial payments and cancellation of an unpaid series. No automatic income credit or divide by zero.
- Link savings deposits and withdrawals to a goal. Net contributions should change once; excessive withdrawal or deletion causing negative goal savings must reject atomically.
- Account inclusion changes the plan without changing balances. Goal progress is recorded contributions, not a verified bank balance.
- Verify manual new-period confirmation. Category limits are reusable targets; full archived period history/rollover is a Version 1 gate.

## Receipt capture and review

- On a fresh offline installation, recognise a receipt without downloading a model. Test declined camera permission, photo import, rotation and all crop edges.
- Use consented/redacted Jamaican receipts: faded ink, glare, folds, long receipts, weighted items, tax, discounts, cash/change and repeated totals. Measure total/date/merchant accuracy separately from item accuracy. No accuracy score is claimed.
- OCR must never save an expense/price automatically. Keep a draft, kill/reopen and find it in Activity. The original OCR draft survives; unsaved review edits are not yet a durable edited draft.
- Edit merchant/date/total, quantity, line totals and package sizes. Future dates, unverified lines and unreconciled totals must reject. Total-only save emits no product prices.
- Test exact and merchant/date/total duplicates, save-anyway acknowledgement and linking an existing matching expense without a second account movement.
- Test no text, unreadable image, crop cancellation and storage-full failures. Temporary captures should be cleaned after processing; retained photos should be encrypted.
- Remove a receipt keeping its expense, then one with its expense. Price observations must disappear. Item corrections currently require removal/re-review.

## Shopping, reports and accessibility

- Test no prices, partial coverage, stale prices, optional items and fractional quantities. Missing prices block a complete verdict. Estimates identify historical sources.
- Compare compatible exact product/pack/unit observations. No barcode aliases, cross-pack matching, live quotes, branch optimisation or prediction range are implemented.
- Set a Groceries limit, spend/refund against Groceries/Needs and check both grocery remainder and safe-to-spend independently.
- Search records/products/branches; compare explicit equal-length windows. Transfers stay outside spending totals.
- Test 320dp phones, 600dp+ windows, 200% font scale, long names/amounts, TalkBack, keyboard focus and dark mode. Wide windows have a rail; fold-hinge/two-pane handling remains a gate.
- Test background app lock, biometric rejection and device-credential fallback on API 26, 29 and 36+. No brief data exposure while locked.

## Backup, privacy and reliability

- Export records/photos and restore onto a fresh installation from setup. Compare every balance, split, bill payment, goal, receipt, price and shopping item.
- Wrong password, modified ciphertext, unsupported version, malformed rows, missing photos and interrupted restore must preserve the current ledger on validation failure. Test the bounded 50 MB format and low-memory behaviour.
- Device-key loss must fail visibly. In-app recovery of an unreadable existing Keystore database is unfinished; retain portable backups and test fresh-install recovery.
- Verify encrypted reopen, WAL/temp files, OEM backup exclusions and logs. Run the compiled encrypted-reopen test; compilation is not device encryption evidence.
- Inspect actual SDK/network behaviour and complete ML Kit disclosures. INTERNET is removed from the merged manifest; this is not a full SDK/IPC audit. Google's [ML Kit disclosure](https://developers.google.com/ml-kit/android-data-disclosure) describes diagnostics/usage collection, so no blanket zero-telemetry claim is made.
- Test CSV quoting/formula neutralisation and explicit local deletion. External backups remain; flash secure erasure is not guaranteed.
- Test private reminders under battery restrictions and after reboot. WorkManager scheduling is approximate.
- Benchmark startup, 10k+ records, OCR p50/p95 and peak image/backup memory on representative lower-end hardware. Snapshot reads and lists are currently not paged; optimise after measurement.

## Public-release gates

Optional identity/cloud backup, key recovery, provider/data-location/cost review, period history, advanced debt/credit-card/multi-currency behaviour, device acceptance, OCR corpus results, SDK privacy review, legal/store disclosures and production signing remain outstanding. This pilot is not store-ready.

## Update 0.2.0 theme/scanner matrix

- Check a fresh launch and existing-profile upgrade on API 26, 30, 31 and 36. Existing balances, receipts, backups and preferences must survive an in-place update.
- Test Light, Dark, AMOLED and System in day/night system modes. On API 31+, exercise wallpaper colors on/off. Try Palm/Ocean/Plum/Terracotta/Gold/Rose and custom white, black, yellow and saturated colors. Check text on every surface, outline, dialog, lock screen, chart and navigation item.
- Test 320dp, landscape, 600dp and larger windows with 100%, 150% and 200% fonts, TalkBack, keyboard open and platform animation scale zero. Confirm full-row checkbox touch behavior and scrolling to every onboarding action.
- Run the new isolated image/OCR and theme UI instrumentation tests. Use real consented/redacted receipts from supermarkets, restaurants, pharmacies, hardware/wholesale stores and gas stations; record total/item recall separately.
- Test 100+ items, repeat purchases, tilted/perspective paper, glare, shadows, blur and faded thermal text. Compare original/enhanced output; detection may abstain. Correct crop mistakes using Restore original photo. Verify no clipped first/last item after tiling.
- Check quantity/unit-price columns, wrapped names, following-line amounts, discounts and inclusive versus additive GCT. Confirm the live reconciliation and unresolved-date warnings.
- Edit metadata/items, save as draft, relaunch and reopen. Verify all edits, including total and quantity, survived and must be rechecked. Rescan failure must preserve the old draft; successful rescan must not create an expense.
- Record processing time and peak memory on low-end hardware. Recognition scores select a candidate rather than proving correctness; review must always remain mandatory.

## Update 0.2.1 controls and settings

- Check setup and main titles below status/notification indicators on notch/cutout devices, landscape and 200% font scale. Check bottom navigation above gesture and three-button system navigation.
- Open dates in transaction, payday, bill, goal and receipt forms. Choose 31 January then February, and switch leap-day years. Verify cleared optional dates stay blank and saved dates remain correct after reopening.
- Enter and paste J$1,234.50 and $1,234.50, edit around commas, remove cents, enter whole dollars with a trailing dot and add cents using the explicit separator. Check exact saved cents. Invalid 12,50 must show an error rather than become 1,250.
- Check bottom navigation and rail in every theme/accent, including AMOLED, with selected/unselected items visible. Whole percentages should show 50%, while fractional values retain only necessary precision.
- More categories must begin collapsed, expand only when tapped, announce their state to TalkBack and preserve all prior account/report/receipt/privacy/backup controls. Test one-category expansion, long text and large fonts.

## Update 0.3.0 charts, motion and calendar

- Home and Plan: switch Needs/Wants/Savings and reconcile exact category totals, refunds, remaining target and over-target values. Verify savings transfers never count as expenses, and all-period goal balances are labelled separately. Exercise empty periods, refund-only periods and fractional/tiny allocation shares.
- Test the thicker ring, percentage labels and meters on 320dp phones, large screens and 200% fonts. Check long category names and large monetary amounts. Verify navigation-panel top/bottom spacing with gesture and three-button system navigation.
- Try Calm, Slide, Expressive and Off, relaunch to check persistence, and set Android animator duration scale to zero. Check tab changes, settings expansion, charts, saved-data updates, keyboard and dialog transitions. No excessive bouncing or lost input focus.
- Calendar: navigate months/years, choose leap days, use text entry, cancel without changes and clear optional dates. Test Jamaica/Bogota and positive-UTC timezones, compact landscape, large fonts and TalkBack.
- Enable app lock: system prompt must appear immediately. Test biometric success/failure/lockout, credential fallback, cancellation, rotation during both prompt types, background/relaunch and process recreation. Confirm no private-content flash, duplicate prompt or authentication loop.
- Check label/checkbox spacing, full-row toggles and camera flash on small screens and with TalkBack.

## Update 0.3.1 forms, controls and allocation

- Bottom panel: check its lower position and reduced padding on gesture/three-button navigation, cutouts, landscape and 200% font scale. All five destinations remain readable and tappable.
- Plan: verify shared-scale allocation bars against exact received income, custom percentages and cent rounding. No-income states must not imply money exists; transfers remain excluded. Recorded spending/refunds remain in the separate category selector.
- Money entry: test expense, income, transfer, linked/unlinked refund, positive/negative adjustment and bill payment. Scroll with the keyboard open, ensure Save stays reachable, test closing/swiping/back, and prevent dismissal/duplicate saves while busy. Exercise category splits, invalid amounts, one-account transfers and conflicting source/destination choices.
- Dropdowns: verify field-width anchoring, selected checkmark, scroll limits, keyboard avoidance, long labels, disabled/empty options and preserved account/refund IDs in all themes.
- Preferences: change Square/Soft/Rounded and Compact/Comfortable, relaunch and verify persistence. Buttons, input fields and menus update immediately. Font scale and 48dp touch targets remain usable.

## Update 0.3.2 merged Plan and selection cues

- Plan has one budget card: one title/income caption, allocation bars, percentage-edit action and category activity. Check zero income, custom allocations, refunds and savings, and compare every value with the ledger.
- Switch all five navigation destinations on compact and wide screens. Verify selected semantics/TalkBack, filled vs outlined icons, label weight, outlined tonal background, and fixed icon/touch positions.
- Try all themes, wallpaper/custom colors, Square/Soft/Rounded corners and animation styles, including Off and system reduced motion. Check 320dp and 200% font scale; no clipped labels or doubled selection backgrounds.

## Update 0.3.3 donut and immediate navigation

- Switch and re-tap all five main destinations: no press ripple, animated highlight or page transition. Selected cues remain immediate. Test keyboard/D-pad focus and TalkBack on both bottom bar and wide rail.
- Plan's allocation is a donut in one merged card. Verify category proportions, exact currency allocations, cent rounding, zero income, zero shares and tiny custom shares. Confirm small/large-font percentages move into the legend without overlapping.
- Test all themes and animation styles. Main navigation remains immediate in every style; charts/settings/category transitions still follow the selected motion setting and Android duration scale.

## Update 0.3.4 entry scrolling and Activity explorer

- Enter an amount and description, open the keyboard, and fling the form down/up. Header and Save remain stable; data stays entered and no edge fling hides the form.
- From a lower section, drag back to the top without lifting: the form must remain. Lift, make a short pull at the top: remain. Make a fresh downward pull of at least 120dp and release: close. Test direction reversals, Android Back, Close and busy saves.
- Switch Expenses, Income, Transfers, Refunds and Adjustments. Chart, exact total, count and list must show the same type/range. Transfers count once; refunds do not mingle with expenses; adjustment signs and zero-net intervals remain meaningful.
- Check pay-period, last-six-month and all-recorded-date ranges, zero intervals, no records, future-dated records, large amounts and interval boundaries. Tap columns and compare exact figures to entries.
- Test compact width, 200% fonts, landscape, TalkBack, all themes and gesture/three-button navigation. Chart columns stay reachable with at least 48dp touch width.
## Update 0.3.5 live budget and recurring bills

- On Home and Plan, record received income and compare each allocation with the selected percentages. Add an expense: the correct category's solid portion and used amount change immediately. Refund/delete an entry and confirm the target is unchanged while usage/remaining refresh.
- Test no income, zero shares, overspending, refund-only periods, different pay periods and large amounts. Used / allocated and Over by text must remain readable in all themes and at large font scales.
- Transfer into a SAVINGS-type account and back out: Savings funding changes by the net movement. Transfers between savings accounts net to zero; ordinary account transfers do not become spending. Check both the category summary and primary ring agree.
- Add a weekly/monthly bill once: Plan and Home show one next occurrence for that series. Expand other dates, pay partially/fully and check that the next unpaid occurrence becomes primary without losing history. Inspect dates before paying.
- Retry a reservation save and confirm it is not duplicated. Two intentionally separate same-name reservations must remain distinct. Check existing recurring installments, paid histories, editing/removal and safe-to-spend calculations remain intact.
## Update 0.3.6 chart colors

- Check Light, Dark, AMOLED and wallpaper-based themes. Needs should remain emerald, Wants blue and Savings violet in the Home and Plan donut and category bars.
- Before recording spending, remaining arcs should have visible color. After an expense, the solid used arc should still be distinguishable from the lighter remaining allocation. Verify exact amounts and labels as well as colors.
- Activity columns should remain bright when unselected; selecting a column should show its underline and update its exact interval amount.

## Update 0.5.0 account types, goals, navigation and scanning

The instrumentation suite now runs green on a device (Pixel 8 Pro, API 37), which covers the
migrations, the backup round trip, the pardna series, the loan payment split and the screens'
structure. These are the checks it cannot make: how the gestures feel, and what the scanners do
with real paper.

### Accounts and their types

- Add one of each type. Each should start protected where its money is not everyday spending, show
  its own badge and hue, and name its balance in its own terms — a card's as what is owed, a
  pardna's as what has been thrown in, an investment's as what went in at cost.
- Give a card its limit, statement and due days and rate. Spend on the card, then pay it from a
  current account. Check the amount owed, the share of the limit in use, the minimum due and the
  month's interest, and that a card paid past its balance reads as in credit rather than as owing a
  negative amount.
- Give a loan its terms. Record a payment and confirm it lands as two records: the interest as
  spending, the principal as a movement into the loan. The balance should fall by the principal
  only. Change the instalment to less than a period's interest and confirm it says the debt never
  clears, with no schedule drawn.
- Set up a pardna. Plan → Recurring should list its throws under Pardna, Home's "coming up" should
  show the next one, and the reminder should fire for it like any bill. Record a throw and check the
  round is released without a spending split. Re-save the plan with a bigger hand and confirm throws
  already made keep their payments.
- Set an emergency fund target and check what it says about months covered against your own recorded
  spending. With no spending recorded it should say so rather than show a figure.
- Add investment and bond holdings and update a value. Every valuation should carry the date it was
  entered for; nothing should look like a live price. Check a bond's coupon, its schedule and its
  return to maturity.
- Add policies of several kinds. Grace should follow the kind of cover — about a month for life,
  none for motor — and the status should move from current through due and grace to lapsed as the
  dates pass.
- Change an account's type and confirm the old type's terms are cleared and the records and balance
  are not. Try deleting an account holding holdings or policies: it should be refused with a reason.

### Goals

- Make a purchase goal, add items, and take an estimate from a recorded receipt price. Check it says
  where and when that price was seen.
- Give a goal a date and record transfers to it over a few periods. Check what it says about the
  rate, the projected arrival and whether the rate is keeping up. Skip a period and confirm the rate
  falls.
- Name a pardna account as a goal's account and record a throw: it should count towards the goal.

### Repeated payments

- On Home, open a repeated expense and pay more than was reserved. The whole payment should leave
  the account and be spending; the reservation should release only what was reserved. Pay less and
  check the remainder stays reserved, then pay less again with "this is the whole payment" ticked
  and confirm the occurrence closes at what was paid.
- Mark a series as one whose amount changes and confirm it opens with an empty field and the
  reserved figure named beneath it.

### Navigation and charts

- The bar and the landscape rail should hold destinations only. Quick Add should be on Home's
  actions and in More → Navigation. A bar saved with Quick Add in it should simply drop it.
- Swipe sideways across Activity and Plan in both directions, at both ends, in RTL, with reduced
  motion and with TalkBack on. The tabs must stay in step with the content. Scrolling the range
  chips and dragging across a chart to pick a bar must still work.
- Change the chart style in Activity and in Insights' last six months. Each should keep its own
  choice. Check every style with TalkBack: each should read its points and offer an action per point.

### The expanded Expenses view and scanning

- Open the expanded chart. One figure should lead, the groups should be separate cards, and the
  exact per-date amounts should start folded. Check 320dp, 200% fonts and landscape.
- Scan a real PDF statement and a photograph of one. Check which way each amount went against the
  page, that a wrapped description joined the row above it, and that a row whose balance does not
  move by its printed amount is named. Import it, then undo the batch. Confirm the scan did not
  become the account's remembered CSV mapping.
- Scan receipts with a voided line, a per-item discount, goods sold by weight, and a price in a
  column that is not the last one.
