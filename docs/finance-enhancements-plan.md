# Finance enhancements — implementation plan

Covers eight requested areas: purpose-built account types, purchase savings goals, actual-amount
recurring payments, receipt and statement scanning, navigation, chart customization, the Expenses
expanded view, and wider presentation of financial figures.

This plan fits the existing architecture rather than adding a parallel one. Nothing in
[Financial and receipt rules](../README.md#financial-and-receipt-rules) changes.

## The one idea the whole plan rests on

**Every new account type is an ordinary ledger account. Its type adds behaviour, not a new kind of
money.** `accounts.openingMinor` plus signed `entries` already produces a balance, positive or
negative, and `scopedFinance` already filters every screen by account. So:

| Type | `included` | What the balance means | How activity is recorded |
| --- | --- | --- | --- |
| Credit card | Protected | Negative = owed | Card purchase is an EXPENSE on the card; paying the card is a TRANSFER from current/cash |
| Loan | Protected | Negative = outstanding principal | A repayment is a TRANSFER cash → loan (principal) plus an EXPENSE (interest); a finance charge is an EXPENSE on the loan |
| Pardna | Protected | What you have thrown in, less draws taken | A throw is a TRANSFER cash → pardna; a draw is a TRANSFER pardna → cash |
| Emergency | Protected | Money set aside | Transfers in and out, as savings works today |
| Investment | Protected | Cost basis contributed | Contribution = TRANSFER in, withdrawal = TRANSFER out; market value is tracked separately per holding |
| Bond | Protected | Cost basis contributed | As investment; a coupon received is INCOME |
| Insurance | Protected | Cash/surrender value (often zero) | Premiums are recurring EXPENSEs; the account is a policy register |

Consequences, all of which are why this shape was chosen:

- No double counting. Protected balances stay out of safe-to-spend exactly as today.
- Transfers stay paired account movements and are never income or spending.
- **Every type-specific scheduled payment is created as a `BillTemplate`** — a pardna throw, an
  insurance premium, a loan instalment, a credit-card payment. That means Plan → Recurring, Home →
  Coming up, the due badges and `BillReminder` notifications all work for the new types with no new
  scheduling or reminder code.
- Reporting needs only one addition: grouping accounts by type, and an assets/liabilities split from
  the sign of the balance.

## 1. Data model

Type detail goes in small sidecar tables keyed by account, not in thirty nullable columns on
`accounts`.

New tables:

| Table | Key | Holds |
| --- | --- | --- |
| `account_credit` | `accountId` | Credit limit, statement day, payment due day, APR (bp), minimum-payment rule |
| `account_loan` | `accountId` | Original principal, annual rate (bp), term, payment frequency, first payment date, scheduled instalment, lender |
| `pardna_plans` | `accountId` | Banker, hand amount, throw frequency, start date, number of hands, the positions this user holds, hands held, whether the banker takes a hand, notes |
| `holdings` | `id` + `accountId` | One investment or bond: kind, name, reference, units, cost, latest valuation and its date; for bonds also face value, coupon rate, coupons a year, first coupon date, maturity date |
| `insurance_policies` | `id` + `accountId` | Insurer, policy number, policy type, premium, premium frequency, next due date, renewal date, sum insured, grace days, notes |
| `goal_items` | `id` + `goalId` | One item behind a purchase goal: name, estimated price, quantity, optional `productKey` link to price history, bought or not |

Column additions:

- `accounts.targetMinor` (nullable) — the target size of an Emergency fund, and harmless elsewhere.
- `goals.targetDate`, `goals.accountId`, `goals.kind` (`GENERAL` / `PURCHASE`).
- `bill_templates.variableAmount` — this payment's amount changes each time (loans, utilities).
- `bill_templates.liabilityAccountId` — the loan or card a payment pays down, so a settlement can
  move principal at the same time.

`FinanceRepository.ACCOUNT_KINDS` grows from `CASH, CURRENT, SAVINGS, WALLET` to add
`CREDIT_CARD, LOAN, PARDNA, EMERGENCY, INVESTMENT, BOND, INSURANCE`.

Room schema 7 → 8 with one reviewed, non-destructive migration and an updated exported schema.
Portable backup format 7 → 8; restore keeps accepting 1–7 by supplying empty arrays for the new
tables. (A second step, 8 → 9, was needed once the pardna work started: see the note at the end.) `clearAllTables`, "Delete local records" and account deletion all need the new tables in
their blast radius; `deleteAccount` removes the account's sidecar row.

Reads join the existing snapshot: one more conflated invalidation flow for the type tables, combined
into `FinanceSnapshot` next to `categoryRules` and `imports`.

## 2. What each account type actually does

Researched per type; the feature set is driven by that research, not generic CRUD. Sources are listed
at the end.

**Credit card.** Limit, utilization (owed ÷ limit) with a meter, statement date and payment due date,
minimum payment, APR, interest cost if only the minimum is paid, and "paid in full this cycle?".
A statement-day reminder is a `BillTemplate` on the card's due day, with a variable amount.

**Loan.** Original principal, rate, term, instalment. Outstanding principal is the account balance.
Derived: next payment date, amortization split for the next payment (interest = outstanding × rate ÷
periods a year, principal = instalment − interest), projected payoff date, total interest to come,
and the effect of paying extra. A repayment posts the interest as an EXPENSE and the principal as a
TRANSFER into the loan account, both in one database transaction, with the split shown and editable.
This is also the answer to request 3.

**Pardna.** Jamaican rotating savings: a *banker* runs it, each member *throws* a contribution each
round, and a member's *hand* is the turn at the whole pool. The app asks for the hand amount, the
frequency, the start date, how many hands are in the cycle, which position(s) in the draw order are
yours, and whether the banker takes a hand. From that it derives: every throw date (created as a
recurring payment, so reminders and Plan already cover them), your draw date(s) and the projected
lump sum, how much you have thrown so far against the whole arrangement, progress through the cycle,
and — once the cycle completes — a one-tap "put this draw toward…" that allocates the lump sum to a
purchase goal (section 3). Supports holding more than one hand, since that is common.

**Emergency.** A target (`accounts.targetMinor`), progress against it, and "covers N months of your
typical spending", computed from recorded monthly spending. A gentle note when the balance is drawn
down below target.

**Investment.** Holdings of a kind suited to a Jamaican personal investor: unit trust, stock,
repo, money market fund, other. Per holding: units, cost, and a user-entered valuation with its date.
Performance shown is the honest arithmetic the app can actually do — total value against cost basis,
gain or loss in money and percent, and contributions and withdrawals over the period. **The app does
not fetch prices and does not pretend to**; a stale valuation is labelled with its date.

**Bond.** Face value, purchase price, coupon rate, coupons a year, first coupon date, maturity date.
Derived: each coupon payment amount and the schedule of future coupon dates (created as expected
income reminders), total expected return to maturity, days to maturity, and current value from the
latest valuation. A received coupon is recorded as INCOME against the bond account.

**Insurance.** Policy type (whole life, term, endowment, health, motor, home, critical illness),
insurer, policy number, sum insured, premium and frequency, next due date, renewal date, grace days.
Premiums become recurring payments; renewal gets its own reminder. Shows premiums paid to date and
days to renewal. Motor cover is flagged as having no grace period, unlike life cover's usual 30 days.

## 3. Savings goals for purchases

`Goal` gains a kind, a target date, a funding account and a list of items. A purchase goal's target
can be the sum of its items' estimated prices, and an item can be linked to a `productKey` so the
estimate uses observed receipt prices (still labelled as historical evidence, per the existing rule).
Progress is the existing goal contribution machinery; the addition is projection — at your recent
contribution rate, the date you reach the target, or what you need to put aside each period to hit a
date. Shown in Plan's Savings section beside the goals that already exist there, and reachable from a
completed pardna.

## 4. Recurring payments with the amount actually paid

Today the Home and Plan "pay" flow prefills the scheduled amount and rejects anything above it
("Payment exceeds this commitment"). Changes:

- A payment may exceed the scheduled amount. The settlement releases the reservation up to what was
  reserved; anything above it is ordinary spending in the same category. Nothing is counted twice.
- A payment below the scheduled amount offers a choice: keep the rest reserved, or settle this
  occurrence at what was paid.
- When the template names a liability account, the payment splits into interest (expense) and
  principal (transfer), prefilled from the loan's terms and editable.
- Templates marked variable prefill the field empty with the scheduled amount as a hint, rather than
  prefilling a figure that is probably wrong.

## 5. Receipt and statement scanning

**Receipts.** `ReceiptRecognizer` already does geometry-aware, dual-pass, tiled OCR; it then flattens
rows to text and `ReceiptParser` re-derives structure from that string. The fix is to stop throwing
the geometry away: the recognizer appends a `[Columns]` section (the same pattern as the existing
`[Image review]` block) carrying each row's cells, and the parser prefers column assignment when it is
there and falls back to today's heuristics when it is not. On top of that:

- more total/subtotal/tax wording, including Jamaican GCT phrasing, "AMT DUE", "TOTAL DUE",
  "BALANCE DUE", "CASH TENDERED"
- void and cancel lines that negate the item above them
- item-level discounts as negative lines attached to the item above
- weight-priced lines (`0.750 kg @ 450.00/kg`)
- wrapped names whose price lands on a later line
- more date forms: month-name-first, `yyyy/MM/dd`, two-digit years, dot separators
- merchant detection that prefers the strongest line in the header block over simply the first one
- per-line confidence carried through to review, so the uncertain lines are the ones you check

A corpus of synthetic receipt texts in `core/src/test` covers each layout. Review and reconciliation
before posting are untouched.

**Statements.** Built on the existing CSV import, not beside it. A new `StatementTextParser` in
`core` takes OCR text and produces the same `StatementRow` list the CSV path produces, so batches,
row fingerprints, duplicate skipping, category rules, provenance and batch undo all work unchanged.
It detects the header row, assigns columns by position, joins wrapped descriptions, reads the running
balance, and **uses the running balance as a checksum** — each row's balance change must match its
amount, and opening + credits − debits must equal closing. Rows that fail are flagged for review
rather than silently imported. PDF statements are rendered page by page with Android's own
`PdfRenderer` and read with the same OCR; photographed statements go through the existing crop and
perspective flow. The import sheet gains "Scan statement" next to "Choose CSV file" and then rejoins
the existing mapping → preview → import stages.

Receipts and statements stay separate flows because they are separate things: a receipt is one
purchase to reconcile against a total, a statement is a ledger to reconcile against a balance.

## 6. Navigation

- Quick Add comes out of the bottom bar, the landscape rail and the default tab list. Saved tab
  preferences containing it are migrated. It stays reachable from Home's action row and from More, so
  nothing is lost.
- Sections with secondary navigation gain horizontal swipe in both directions, in sync with the
  existing controls: Activity's record-type tabs and Plan's Overview / Income / Recurring. A shared
  helper does it once. Child gestures win first in Compose, so the range chips' horizontal scroll and
  the chart's own drag-to-select keep working; the page swipe only sees what they do not consume. It
  respects the motion preference and leaves the tap targets and TalkBack behaviour alone.

## 7. Chart customization

A `ChartStyle` choice (bars, line, area, ranked) stored per section, selected from that section's own
menu, so sections are independent. A line/area renderer joins the shared chart kit in `Charts.kt`
with the same contract the others keep: value text in text colours, a headline sentence, a spoken
summary and per-point accessibility actions. Applies to the Activity chart and to the Insights
sections; no section's choice affects another, and the underlying data is unchanged.

## 8. Expenses expanded view and wider presentation

The expanded Activity chart (`ActivityChartDialog`) is redesigned around hierarchy: one hero figure
with its comparison, then clearly separated blocks for the period controls, the chart, the per-bar
amounts (collapsed by default) and the category breakdown, using the existing `YardSpace`,
`MoneyCard` and `SectionHeading` tokens rather than new ones. Fewer competing figures per screen, more
air between groups, and the important number always the largest thing in its block.

The wider review covers: account rows that say what type of account they are and what their balance
means, the Activity list row (three stacked lines plus an amount is cramped), and the Accounts page
grouped into cash, protected, credit, loans, investments and policies with assets and liabilities
totalled. Theming, accent, corner, spacing and motion preferences and accessibility behaviour are
unchanged throughout.

## Stages

Each is its own commit, with the build and the existing tests green.

1. Schema, migration, backup, account kinds, repository API, unit tests — no UI yet.
2. Account detail screens per type; Accounts page grouping and assets/liabilities.
3. Pardna end to end: plan setup, throws as recurring payments, draws, progress, reminders.
4. Purchase savings goals with items and projections; Plan integration; pardna → goal allocation.
5. Actual-amount recurring payments and the loan interest/principal split.
6. Navigation: Quick Add removal and migration; swipe between secondary sections.
7. Chart style selection and the line/area renderer.
8. Expanded Expenses view redesign and the wider presentation pass.
9. Receipt parser robustness and its test corpus.
10. Statement scanning into the existing import pipeline.
11. README, docs and manual-test checklist updates.

## Deliberately out of scope

- **No market or rate data is fetched.** Investment and bond values are what you entered, labelled
  with when you entered them. There is no price feed and no projection dressed up as one.
- **No investment or insurance advice.** The app reports your own figures and arithmetic on them.
- Insurance accounts carry a cash/surrender value only; premiums live in the ledger as expenses.
- Multi-member pardna bookkeeping (tracking what *other* members owe) is not included — this is a
  personal budgeting app, and you track your own hands and throws.
- Nothing changes about local-only storage, app lock, or the no-account posture.

## Sources consulted

Pardna mechanics: [njangionchain.com](https://njangionchain.com/learn/pardna),
[diaspora-link.com](https://www.diaspora-link.com/ziganya/what-is-a-partner-hand),
[groupvestors.com](https://www.groupvestors.com/blog/partner/), and the economics literature on the
Jamaican Partner ([ScienceDirect](https://www.sciencedirect.com/science/article/abs/pii/S0304387899000401)).
Bonds: [FINRA bond glossary](https://www.finra.org/investors/learn-to-invest/types-investments/bonds/bond-glossary),
[OpenStax, characteristics of bonds](https://openstax.org/books/principles-finance-2e/pages/10-1-characteristics-of-bonds).
Jamaican investment products: [FSC collective investment schemes report](https://www.fscjamaica.org/wp-content/uploads/2022/04/Collective-Investment-Scheme-CIS-and-Unit-Trust-Final-Report.pdf),
[JCSD Trustee Services](https://www.jamstockex.com/about/subsidiaries-divisions/jcsd-trustee-services-limited-jcsdts/),
[Barita money market fund](https://www.barita.com/unit-trusts/money-market-fund/).
Jamaican insurance: [ICWI grace period](https://icwi.com/jamaica/2014/11/28/do-i-have-a-grace-period/),
[Key Insurance FAQs](https://keyinsurancejm.com/Files/faq/FAQs.pdf),
[life insurance in Jamaica](https://www.my-island-jamaica.com/10-things-to-know-about-life-insurance-in-jamaica.html).
Credit card tracking: [Quicken Simplifi credit card details](https://support.simplifi.quicken.com/en/articles/14624970-using-credit-card-details).
Statement extraction: [deterministic PDF statement extraction and running-balance verification](https://dev.to/jasonguo/deterministic-pdf-bank-statement-extraction-and-running-balance-verification-in-typescript-30ne).
Receipt parsing: [CORE / ReceiptSense post-OCR parsing dataset](https://arxiv.org/html/2406.04493v2).

## What changed while this was built

Two things came out differently from the plan above, both recorded here because the reasoning
matters more than the plan did.

**A recurring payment needed to be able to finish.** The plan said every type-specific scheduled
payment becomes a `BillTemplate`, and that held — but a pardna runs for one round per hand and then
ends, and a series had no end date, so its throws would have gone on for ever. Schema 9 adds one:
a series with a last date stops there, and every payment made before this keeps no end date and
runs on as it always has. A loan's term and a policy's cover can use the same field later.

**The rate a goal is fed at is measured over the stretch it was fed.** The first version divided
everything paid in by the periods since the first payment, which counted a period nothing had gone
into yet and overstated the rate by half. It now divides by the periods from the first payment to
the last, that first one counted. A skipped period lowers the rate, which is right; a gap since the
last payment does not, because the stretch saved over is what is being measured.

One invariant was deliberately relaxed, and the reason is in
[Financial and receipt rules](../README.md#financial-and-receipt-rules): a debt payment may settle
its reservation from either leg, because it genuinely is both an expense and a movement.
