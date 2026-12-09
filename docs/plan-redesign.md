# Plan redesign integration

Implemented from the five supplied PNG references and the HTML in `Integration notes-html.zip`.

## Screens and controls

- Plan keeps the existing navigation item and account picker, with Overview / Income / Recurring tabs.
- Overview: take-home summary, spent/hatched committed/free budget bars, upcoming bills, projected savings, safe-to-spend explanation, and existing payday/category-limit/goal controls.
- Income: frequency entry, gross conversion, expandable deductions, net conversion, actual-pay override, and explicit Save income. Income changes do not post cash to the ledger.
- Recurring: normalised monthly/annual/weekly costs, filters, expandable groups, mark paid, pause/resume, edit, delete, and persistent empty groups.
- Payment sheet: all reference frequencies including a custom number of days; categories, groups, notes, annualisation, matching; the funding-account field supports an unassigned default, and due time remains available through an optional control.
- Home's safe-to-spend card opens the same breakdown used in Plan. The sheet can navigate directly to Income or Recurring.
- Bricolage Grotesque and DM Sans are bundled offline with OFL licenses in `docs/licenses`.

## Integration decisions

- Sample amounts and "Sample data" labels are not inserted into personal records.
- No stored spending-view preference existed in the inspected repository. Added it to onboarding and Settings, defaulting older records to Monthly. The take-home summary follows this preference; budget bars are explicitly labelled with the actual pay-period dates.
- Until gross income or an actual-pay override is configured, existing users retain the cash-balance safe-to-spend calculation. The explanation labels this clearly. Configured income uses net pay less savings target, remaining Needs/Wants commitments, and Needs/Wants spending.
- Recurring matching is explicit. A prior Activity payment settles a historical occurrence; it cannot silently pay the upcoming occurrence. A transaction already linked to a payment cannot be linked twice.
- Paused payments retain their occurrences and history; resuming restores unpaid/overdue dates. Deletion removes unpaid dates, retaining paid ledger history.
- Income and allocation targets belong to the user; selecting an account filters spending and assigned recurring payments. The overview labels the shared income/target scope.
- Database version 7 migrates version 6 non-destructively; portable backups support versions 1–7, including old-column defaults and the new group table.

## Tax estimate

IncomeEstimate uses effective-dated rows selected by payday. The estimate annualises a recurring salary at the selected row's rates, rather than calculating a historical calendar-year return. Annual net conversions are therefore a current-rate planning estimate, not the blended 2026 annual filing result.

The reference's Education Tax label says 2.5%; the integration notes and official source say **2.25% of gross less NIS**. The implementation uses 2.25%. Amounts retain cents instead of copying rounded sample numbers.

Sources checked 22 October 2026:

- [TAJ announcement via JIS: threshold effective 1 April 2026](https://jis.gov.jm/increase-in-income-tax-threshold-now-in-effect/)
- [Ministry of Finance: NIS contribution and ceiling changes](https://www.mof.gov.jm/securing-nis-for-the-future/)
- [MLSS annual report: J$5M insurable ceiling](https://www.mlss.gov.jm/wp-content/uploads/2025/09/MLSS-Annual-Report-2021-22.pdf)
- [NHT: employee contributions](https://www-1.nht.gov.jm/news-article/more-tax-its-benefit)
- [Ministry of Finance: Education Tax rates](https://www.mof.gov.jm/wp-content/uploads/Tax-Expenditure-Statement-2025.pdf)
- [Ministry of Finance: PAYE bands](https://www.mof.gov.jm/wp-content/uploads/2022_21.pdf)

Pensions, age exemptions, bonuses, overtime and second-job reconciliation are outside this basic estimate, as noted in the supplied integration document and Income screen.

## Verification

Focused checks live in `IncomeEstimateTest`, `PlanCalculationsTest`, `PlanPersistenceTest`, and `PlanRedesignUiTest`. They cover tax dates/bands, the reference safe-to-spend arithmetic, settlement invariance, pauses, migration, duplicate-safe linkage, navigation, edits and large text. `ShopBackupTest` covers legacy backup compatibility. `PlanRedesignUiTest` captures review images to the runner's `additionalTestOutputDir/plan-review` when available.

### Final visual review (22 October 2026)

Reviewed captured Overview, Income, Recurring, recurring-editor and safe-to-spend screens against all five supplied PNGs on the Pixel 8 Pro. Corrected summary wrapping, encoding, currency formatting, net-income row alignment, sheet header spacing and large-text budget columns after inspection. The native date picker and existing configurable bottom navigation are retained. Financial values come from fixtures or saved records, rather than hardcoded mockup totals.

The phone's bold-text accessibility setting remains unchanged. Reference screenshots use a test-only regular-font resolver; the production UI honors system settings. The large-text test uses a 320 dp viewport at 200% text scale. Screenshots are complete display captures, including the test host's unused right margin and the Android keyboard where relevant.

Review images: [Overview](screenshots/plan-redesign/overview-top.png), [Income](screenshots/plan-redesign/income-bottom.png), [Recurring](screenshots/plan-redesign/recurring-top.png), [payment editor](screenshots/plan-redesign/recurring-editor-top.png), [explicit duplicate match](screenshots/plan-redesign/new-recurring-match.png), [safe-to-spend](screenshots/plan-redesign/safe-bottom.png), [large text](screenshots/plan-redesign/overview-large-text.png).

### Validation results

All Gradle checks used the managed `gradle_run.py` wrapper. The six-class device run passed all 17 tests. The final Plan UI rerun passed all eight tests, including the added explicit-linking test (18 distinct targeted device tests across these runs). Migration and legacy-backup checks passed. Earlier compilation, screenshot-capture and encoding failures were corrected and rerun successfully.

| Validation question | Bounded answer | Nested Gradle command |
| --- | --- | --- |
| “Does the redesigned Plan compile and do core tests pass?” | Did not pass; corrected/retried in subsequent checks | `.tooling/gradlew-ui.cmd :app:compileDebugKotlin :core:test --console=plain --no-scan` |
| “Does the redesigned Plan compile and do core tests pass?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :app:compileDebugKotlin :core:test --console=plain --no-scan` |
| “Do Plan compile, income calculation tests, and device UI/persistence tests pass?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :core:test :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid .testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest --console=plain --no-scan` |
| “Do Plan compile, income calculation tests, and device UI/persistence tests pass?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :core:test :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest --console=plain --no-scan` |
| “Do the revised Plan UI, calculation, migration, and legacy-backup tests pass?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :core:test :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest,jm.yardmoney.data.ShopBackupTest,jm.yardmoney.ui.ActivityPlanDesignUiTest --console=plain --no-scan` |
| “Do the final Plan sources, device tests, host tests, and Android lint checks pass?” | Passed | `.\.tooling\gradlew-ui.cmd :core:test :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain --no-scan` |
| “Do the final styled Plan screens build, and do the new safe-to-spend regression tests pass?” | Passed | `.\.tooling\gradlew-ui.cmd :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin --console=plain --no-scan` |
| “Does Android lint pass on the final Plan implementation?” | Passed | `.\.tooling\gradlew-ui.cmd :app:lintDebug --console=plain --no-scan` |
| “Do final Plan device tests and screenshot capture pass on the reconnected Pixel?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest,jm.yardmoney.data.ShopBackupTest,jm.yardmoney.ui.ActivityPlanDesignUiTest,jm.yardmoney.ui.LiveBudgetAndBillsUiTest,jm.yardmoney.ui.BudgetActivityUiTest --console=plain --no-scan` |
| “Do final Plan device tests and screenshot capture pass on the reconnected Pixel?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest,jm.yardmoney.data.ShopBackupTest,jm.yardmoney.ui.ActivityPlanDesignUiTest,jm.yardmoney.ui.LiveBudgetAndBillsUiTest,jm.yardmoney.ui.BudgetActivityUiTest --console=plain --no-scan` |
| “Do the visual-review fixes and all targeted Plan device checks pass?” | Passed | `.\.tooling\gradlew-ui.cmd :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest,jm.yardmoney.data.PlanPersistenceTest,jm.yardmoney.data.ShopBackupTest,jm.yardmoney.ui.ActivityPlanDesignUiTest,jm.yardmoney.ui.LiveBudgetAndBillsUiTest,jm.yardmoney.ui.BudgetActivityUiTest --console=plain --no-scan` |
| “Do the final currency, sheet spacing and summary label refinements pass the Plan UI tests?” | Passed | `.\.tooling\gradlew-ui.cmd :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest --console=plain --no-scan` |
| “Do the final responsive layouts and explicit recurring-payment match flow pass on device?” | Passed | `.\.tooling\gradlew-ui.cmd :app:connectedDebugAndroidTest -PdeviceTestInstall=true -Pandroid.testInstrumentationRunnerArguments.class=jm.yardmoney.ui.PlanRedesignUiTest --console=plain --no-scan` |
| “Does the final normal debug APK build with host tests and Android lint passing?” | Did not pass; corrected/retried in subsequent checks | `.\.tooling\gradlew-ui.cmd :app:assembleDebug :app:testDebugUnitTest :core:test :app:lintDebug --console=plain --no-scan` |
| “Does the test-only configuration fix compile and clear Android lint?” | Passed | `.\.tooling\gradlew-ui.cmd :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain --no-scan` |

Final normal debug APK: app/build/outputs/apk/debug/app-debug.apk (application ID jm.yardmoney). All 166 host tests passed (96 core, 70 app). Android lint and device-test compilation passed after updating the test-only font resolver to observe LocalConfiguration. git diff --check passed.

The managed Gradle workflow finished successfully; finish removed only wrapper-owned temporary logs.
