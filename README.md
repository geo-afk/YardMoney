# YardMoney

**Understand your money before payday.** YardMoney is an Android budgeting app for managing Jamaican dollars, everyday spending, bills, savings and receipts in one place.

The current **0.4.2 local pilot** stores financial records on your device and works without an account. It uses a green Material interface with adjustable themes, spacing, corners and motion. Optional online accounts and cloud backup are planned for the first public release; they are not implemented in this pilot.

[User guide](#using-yardmoney) · [Developer setup](#developer-setup) · [Testing](#testing-and-verification) · [Architecture](#architecture-and-source-map) · [Issues](https://github.com/geo-afk/YardMoney/issues) · [MIT license](LICENSE)

## Contents

- [Project status](#project-status)
- [Who it is for](#who-it-is-for)
- [Features](#features)
- [Install and start](#install-and-start)
- [Using YardMoney](#using-yardmoney)
- [Privacy, security and backup](#privacy-security-and-backup)
- [Developer setup](#developer-setup)
- [Build and install from source](#build-and-install-from-source)
- [Testing and verification](#testing-and-verification)
- [Architecture and source map](#architecture-and-source-map)
- [Financial and receipt rules](#financial-and-receipt-rules)
- [Troubleshooting](#troubleshooting)
- [Contributing and support](#contributing-and-support)
- [Documentation and references](#documentation-and-references)
- [License](#license)

## Project status

| Item | Current state |
| --- | --- |
| Version | 0.4.2, Android version code 13 |
| Availability | Development pilot; no production store release configured |
| Currency | Jamaican dollars (JMD), displayed as J$ where applicable |
| Android support | Android 8.0 / API 26 minimum; compile and target API 36 |
| Accounts and connectivity | Local use without sign-in; optional identity and cloud backup remain planned |
| License | MIT; copyright 2026 Geovanni Stewart |

Camera usability, real-receipt accuracy, fresh-device recovery, background reminders and a broader accessibility/device matrix still need manual validation. See [the device checklist](docs/manual-testing.md).

## Who it is for

YardMoney helps people who want to:

- See what is safe to spend before their next payday.
- Keep bills and protected savings separate from everyday spending money.
- Start with a 50% needs, 30% wants and 20% savings plan, then customize it.
- Record spending manually or use receipt scanning to reduce typing.
- Review spending by category and compare shopping prices recorded from their own receipts.
- Keep control of local records without a required online account.

This pilot is a manual financial tracker. It does not connect to banks, move money, calculate full payroll or provide multi-currency accounting. Its guidance depends on the balances, transactions and commitments you enter.

## Features

| Area | What you can do |
| --- | --- |
| Home | Review safe-to-spend guidance, daily guidance, upcoming commitments and your allocation chart |
| Activity | Switch record types and date ranges to explore a column chart and matching list; record income, expenses, transfers, refunds and adjustments |
| Plan | Customize category percentages, review allocation donuts and category activity, manage bills and savings goals, and save for specific things with a target date and a projected arrival |
| Shop | Build checklists, use recorded product observations and manual estimates, and review price coverage and affordability |
| Price guide | Compare a dated CAC grocery sample, preview/import price CSVs, and optionally look up barcode product details with an offline cache |
| Accounts | Group every account by what it is — everyday money, money set aside, what you owe, what is invested, cover — with what you hold less what you owe |
| Account types | Give an account the behaviour its type implies: a credit card's limit, dates and interest; a loan's rate, instalment and payoff date; a pardna's banker, hand and draw order; an emergency fund's target; investment and bond holdings; insurance policies, premiums and renewals |
| More | Edit your profile and pay details, manage every account setting (name, type, opening balance, spendable, target, delete), and expand grouped settings for appearance, insights, reminders, security and data controls |
| Receipts | Capture or import images, adjust crop/perspective, run bundled OCR, review extracted items and reconcile totals |
| Reports | Search local records, review merchant/category/monthly summaries, compare date periods and export CSV |
| Appearance | Choose light, dark, AMOLED or system modes; dynamic colors or custom accents; corners, spacing and motion |
| Quick Add | Parse a smart line, edit suggested fields, reuse recent expenses and manage merchant category rules; reached from Home's actions and from **More → Navigation** |
| Share and paste | Review shared alert text, crop shared photos or paste alert text explicitly; app lock protects incoming content |
| Statement import | Map CSV columns and dates, or scan a PDF or photographed statement whose running balance settles each amount's direction and checks the rows; review rows, skip duplicates, import selected records and undo a batch |
| Charts | Choose bars, a line, a filled area or ranked totals for each charted section, independently |
| Security | Encrypted database, saved receipt previews, optional device authentication, photo-free password-encrypted backups and local deletion |

### Interface details

The app uses Material calendar date selection, dollar prefixes and grouped currency input, themed navigation, anchored dropdowns, expandable settings and a scrollable money-entry sheet. Home and Plan donuts compare live category usage with allocated targets, with two-color usage bars: green Have is the remaining allocation and orange Used is recorded usage. Remaining amounts and explicit over-target figures stay visible. Their solid portions update as records change.

The money-entry form scrolls independently of its sheet. Returning to the top keeps it open; a new deliberate downward pull at the top closes it. The fixed Save action remains reachable with the keyboard open.

Main navigation follows the selected motion preference: Calm, Slide, Expressive or Off. Corner preferences are Square, Soft and Rounded; spacing preferences are Compact and Comfortable. Wider windows use a scrollable navigation rail with the same saved shortcuts. Choose your shortcuts in **More → Navigation**. More remains available for settings and navigation customization. Use the up/down arrows beside selected tabs to save their order, including the position of More; the bottom bar and landscape rail use that same order. **Insights**, **Search** and **Accounts** are independent destinations, available as shortcuts rather than inside More.

The bar holds destinations only. Quick Add is the first of Home's actions and is also in **More → Navigation**; a bar saved with it still in the list simply drops it. In a section with its own tabs — Activity's record types, Plan's Overview, Income and Recurring — a firm sideways swipe moves between them in either direction, alongside the tabs. The tabs stay the control everything works through, so the bar and the content always agree, and anything that handles its own sideways gesture (the range chips, dragging across a chart to pick a bar) keeps working untouched.

### Reliability and responsiveness

The system authentication prompt opens when app authentication is required. If you cancel or authentication fails, YardMoney stays locked and offers an **Unlock** action to try again. If the device screen lock was removed, the lock screen explains how to restore access. Forms and navigation state are retained across lock/unlock.

Date pickers disable dates outside the range accepted by the relevant form. Exceeded category limits display **Over by** in the error color, section titles are marked as headings for TalkBack, and reminders use a dedicated status-bar icon. Receipt-photo processing handles memory exhaustion with a readable error, while reminder retries are capped.

Shopping checkbox updates, category-rule edits and statement-mapping updates read their own tables separately from the ledger, avoiding a full ledger reload for those edits. Recurring bill generation looks up existing occurrences once per bill series, and reports/category-limit totals are reused when their underlying data has not changed. These are implementation improvements; no before/after speed benchmark has been recorded.

## Install and start

You need a device running Android 8.0 or newer. This repository contains source code; generated APKs, local SDKs and signing keys are excluded from Git.

For a development installation, follow [build and install from source](#build-and-install-from-source), or obtain a verified development APK from the maintainer. The [0.4.2 development prerelease](https://github.com/geo-afk/YardMoney/releases/tag/v0.4.2) includes an installable APK and checksum from an earlier source revision. Build the current source to try the newer capture and statement-import features; this README update does not publish a replacement APK. Play Store distribution is not configured.

The debug build uses a development signing certificate. The optimized release build is unsigned until release signing is configured; it cannot be installed as a finished production release.

On first launch:

1. Enter your real starting balances and payday information.
2. Optionally enter typical take-home pay to guide your plan.
3. Start with the default allocation or customize it in Plan.
4. Record actual money received, bills and spending as they happen.
5. Review the Home page before deciding what to spend.

The app starts with your own empty data. It does not preload fictional money. **Entering typical pay does not add money to an account.** Record actual income when you receive it.

## Using YardMoney

### Accounts and starting balances

Create the accounts you want to track, such as cash, a current account, savings or a wallet. An account can be included in spendable money or marked as protected. Protected savings remain visible without becoming available spending money.

A starting balance records money already held. Income records money newly received. Keep these concepts separate so your spending guidance and income-based allocation stay meaningful.

### Needs, wants and savings

The default allocation divides recorded income into 50% needs, 30% wants and 20% savings. For example, J$82,000 of received income allocates J$41,000 to needs, J$24,600 to wants and J$16,400 to savings.

You can change the percentages. They must total exactly 100%; the rebalance preview helps you review the result. Category targets describe your plan, while category activity shows what you recorded. An allocation is not a bank transfer or an automatic savings deposit. Savings usage includes category spending plus net transfers into SAVINGS-type accounts for the current period; withdrawals reduce the funding measure. Ordinary transfers remain excluded from expenses.

### Safe to spend and daily guidance

Safe to spend begins with balances in included accounts, then subtracts applicable outstanding commitments due by the next payday, including commitments without a due date. Protected account balances are excluded from the starting pool.

For example, J$42,000 of included balances with J$23,580 reserved leaves J$18,420 safe to spend. With seven days until payday, daily guidance is approximately J$2,631.42. It uses whole cents and may leave a small remainder.

The app does not subtract category targets again as additional commitments. Daily guidance is unavailable when there are no days remaining or no positive safe amount. Review missing or incorrect entries before relying on a figure.

### Record money

Use the plus action and choose the appropriate transaction:

- **Income:** money you actually received.
- **Expense:** spending from an account, with a category or category splits.
- **Transfer:** movement between your own accounts; it is not new income or ordinary spending.
- **Refund:** returned spending, optionally linked to the original expense.
- **Adjustment:** a correction to reconcile a balance with reality.

Enter the amount, account and date, then review optional details before saving. The grouped form scrolls while the Save action remains reachable. Transfers need different source and destination accounts.

### Quick Add and category rules

Open **Quick Add** from your selected shortcuts. A smart line such as “taxi 600 cash yesterday” fills the editable expense fields directly. The info icon explains the syntax. Amount, account and category stay visible; description, date and budget group are under **Optional fields**. The date defaults to today, and a sole account is preselected. Nothing is recorded until **Save expense**. There is no separate details or preview route. Account matching ignores letter case; amounts accept commas, decimals, currency prefixes and a k abbreviation.

The amount, category, account and date suggestions remain editable. Missing or ambiguous values show **Not specified**; choose them before saving. The parser understands today, yesterday, weekdays and day/month dates, and does not accept future transaction dates. Parsing never saves money automatically.

Up to six repeat chips suggest frequent/recent expense combinations from the last 60 days. Tap to prefill an expense. Changing a category can offer an **Always use** snackbar action. Accept it to save a merchant rule; manage exact/contains rules and optional account bindings in **More → Category rules**. Rules apply to Quick Add, detailed expense entry, reviewed receipt confirmation, shared/pasted alerts and statement imports. A more specific matching rule takes priority.

### Share or paste an alert

From another app's Share menu, choose YardMoney for plain text, a photo, a PDF statement or a CSV statement. A shared photo asks whether it is a receipt or a statement page. When app lock is enabled, incoming content waits until you authenticate. An existing editor stays open before the new share is handled.

Shared text opens a review sheet with amount, merchant, income/expense direction and date suggestions. Tap **Review record**, choose missing fields and confirm the transaction in the normal editor. Generic words such as purchase, payment, debited, received and credited help identify direction; conflicting directions or multiple amounts need your review.

For clipboard capture, open **Quick Add → Paste alert text**, then tap **Paste alert text** in the review sheet. The app reads the clipboard only on that tap. Shared photos marked as receipts open the existing crop/OCR flow; statement pages, PDFs and CSV files open the statement importer. None of these entry points auto-save records.

### Scan or import a statement

Open the statement sheet from **Home → Statement**, from **Activity → Scan or import a statement** (Activity also offers it when the account in view has had no record for a week), from **More → Bring in records**, or by sharing a PDF, photo or CSV to YardMoney. Records go into the account selected in the header unless you choose another.

- **Photograph pages** uses the receipt camera one page at a time. Add each page in order, then read them together so the running balance carries across pages. Photographed pages are deleted once read.
- **Choose a PDF or photo** reads a statement file the same way.
- **Choose a CSV file** follows the steps below.

1. Choose a CSV file, or share one to YardMoney.
2. Choose a UTF-8 CSV file. Commas, semicolons and tabs are detected; quoted commas/newlines, a UTF-8 BOM and CRLF line endings are supported. Limits are 20 MB and 20,000 data rows.
3. Choose the target account and whether the first row contains column names. Map date and description, then either a signed amount column or separate debit and credit columns. Balance is optional.
4. Choose the date format explicitly: `dd/MM/yyyy`, `MM/dd/yyyy` or `yyyy-MM-dd`. This resolves dates such as `01/02` without guessing.
5. Tap **Preview rows** and review each include toggle. Invalid rows cannot be imported. Possible duplicates are skipped by default; enable **Allow selected duplicate rows** before deliberately selecting them.
6. Confirm the selected rows. The importer shows progress and saves the batch atomically; a rejected write leaves no partial batch. Matching category rules apply to imported descriptions.
7. Use **Undo import** on the result screen or under **Previous imports** to remove that batch. Remove linked refunds or receipts first if they prevent undo.

Signed negative amounts are expenses and positive amounts are income. Debit/credit columns represent spending/receipts separately; grouped amounts and parentheses for negative signed amounts are supported. Duplicate comparison uses the account, date, signed amount and whitespace-normalized description. The account's column mapping is remembered. Importing the same file with the same account and mapping again adds no records; undo the batch before changing its row selection and reimporting.

The raw statement file is not copied into app storage. Parsed rows stay in memory while reviewing, including through rotation and lock/unlock. Saved import records retain batch provenance so undo is possible.

CSV import is separate from backup restoration. YardMoney's transaction export includes a type column and positive expense amounts; convert that export to signed amounts or debit/credit columns before using this importer. Use an encrypted portable backup to restore the complete app state.

### Bills, commitments and savings goals

Choose **Plan → Add recurring payment** to set a name, amount, funding account, first due date and due time in Jamaica. Repeat daily, weekly, every two weeks, monthly, quarterly or yearly. Monthly and quarterly payments retain the original day after shorter months; yearly February 29 payments return to that date in leap years. Scheduled times are shown with each due date; notifications continue to use the existing daily bill reminder. Record a payment when it happens to update your account balance. Partial payments reduce the outstanding commitment as well as the relevant account balance. Review the remaining amount rather than treating a partially paid bill as settled.

Recurring bills appear once with the next unpaid date; expand other scheduled dates to review or pay individual occurrences. Repeated saves of one reservation request are protected against duplicate insertion.

Savings reservations earmark money still held in a spendable account. Moving that money into a protected savings account should not reserve it a second time. Track contributions and withdrawals against goals to keep goal progress aligned with your recorded movements.

### Scan and review receipts

1. Capture a photo or import an image. Use even lighting, avoid glare and keep the paper in focus.
2. Review the image, crop and perspective. Ambiguous scenes retain the full image rather than inventing a paper boundary.
3. Run OCR and inspect the merchant, date, currency, items and total.
4. Correct recognition errors and reconcile the receipt before confirming it.
5. Save the reviewed receipt and its expense relationship only when the figures are correct.

OCR suggestions do not post money automatically. Duplicate warnings need review, and an existing expense can be linked rather than recording the same purchase twice. Total-only receipts are supported when item extraction is unsuitable. Bundled recognition and tiled processing support long receipts, but real Jamaican receipt accuracy has not yet been measured against a representative corpus.

### Shopping and reports

Reviewed receipt items can supply product and price observations with branch/date and quantity information. Use them alongside manually entered estimates in a shopping checklist. Coverage indicators help show which estimates have supporting observations; an old observation is not a live retailer price.

Use local insights to search, compare spending periods and inspect category or merchant totals. CSV export creates a readable financial file for use elsewhere. Text that could be interpreted as a spreadsheet formula is neutralized on export. CSV is not an encrypted recovery backup.

## Privacy, security and backup

Financial records are held locally. Internet permission supports optional, explicit barcode lookups against Open Food Facts. A lookup sends the entered barcode, the app's identifying User-Agent, and country/language parameters; it does not upload financial records, receipts or shopping lists. The provider also receives normal connection metadata such as the device's IP address. Product results are cached on this device. Receipt recognition and the bundled price guide work offline. This does not establish a blanket zero-telemetry claim for the device, OS or bundled third-party components, nor does it complete a privacy audit.

### Shopping reference data

Open **Shop → Price guide & barcode lookup** or use **Browse price guide & barcodes** while editing a list. Prices are estimates and enter a list only after a store observation is selected. They never create a transaction or change safe-to-spend calculations. Different brands, variants and package sizes are kept separate; barcode matches do not automatically acquire a store price.

The bundled dataset contains 30 factual observations for 10 packaged products at Mega Mart (Waterloo Road), General Food Supermarket (Liguanea), and Super Shoppers Fair (Washington Boulevard), transcribed and visually checked against the [CAC September 2–3, 2026 grocery survey](https://www.cac.gov.jm/portal/index.php/special-features/publications/category/21-consumer-alert?download=620:consumer-alert-survey-of-grocery-item-september-2-3-2026). The observation date is recorded as September 3, the end of the survey window. Published prices include tax where applicable. This is a limited Corporate Area sample, not current availability or island-wide coverage. Prices over 30 days old are labelled. CAC is the source, not an endorsement of YardMoney.

Use **Save CSV template** for newer observations. The normalized UTF-8 CSV columns are `product,brand,pack_size,store,area,observed_date,price_jmd,currency,source,source_url`. All fields are required; dates use `yyyy-MM-dd`, currency must be `JMD`, source URLs must use HTTPS, and prices are positive decimal Jamaican dollars with up to two decimal places. Imports are bounded to 1 MB and 3,000 observations, previewed before saving, and stored separately from financial data. Reimporting the same product/brand/pack/store/area/date/source URL replaces that observation; different dates remain in history. Legacy CSVs and PDFs require conversion to this template. The app does not scrape CAC automatically.

**Barcode → Scan barcode** opens the back camera with a guide and optional light. CameraX and the [bundled ML Kit barcode decoder](https://developers.google.com/ml-kit/vision/barcode-scanning/android) read product codes on the device; camera frames are not saved or uploaded. Supported formats are EAN-13, EAN-8, UPC-A, UPC-E (expanded to UPC-A), and valid numeric GTINs in ITF/Code 128. The scanner checks the product number, waits if multiple different codes are visible, and closes after one accepted result. Camera access is requested only when opening the scanner. **Enter barcode instead** remains available if access is denied, the camera is unavailable, or the symbol is damaged.

After a scan, product lookup uses the documented Open Food Facts v3 endpoint with a custom User-Agent and a maximum of 15 online requests per minute in the reference repository. It sends the decoded barcode and retrieves names, brands and package sizes, with no price inference. Saved results work offline; old results are labelled and can be explicitly refreshed. Missing products retain the manual-item path. Open Food Facts data is community supplied, so check the package. Database attribution: **Open Food Facts contributors**, [ODbL and Database Contents License](https://world.openfoodfacts.org/terms-of-use). No product images are downloaded. Consult the provider's API usage registration and current terms before a public rollout.

**Sources → Clear saved reference data** removes imported prices and barcode results while retaining the bundled survey and saved lists. Reference caches are held in the app's private no-backup directory and are not included in portable financial backups. The Sources tab also opens official STATIN, BOJ, NWC and JPS pages; these are reference links, not automatic inflation, exchange-rate or utility-account integrations. Open Prices is linked for exploration; its unverified Jamaican coverage is not used for estimates.

| Protection | Implementation and practical limit |
| --- | --- |
| Ledger storage | Room backed by SQLCipher; database encryption key protected through Android Keystore |
| Receipt capture | New scans use temporary image processing; reviewed text/items supply saved receipt previews; photos are excluded from new backups and legacy restores |
| App access | Optional system biometric/device-credential authentication; prompt appears when authentication is required |
| Screen content | Secure-window protection restricts ordinary screenshots and screen capture |
| OS backup | Automatic app backup disabled; explicit data-extraction exclusions configured |
| Portable backup | Password-derived authenticated encryption, independent of the original device's Keystore |
| Local control | Export and deletion tools available in the app |

Portable backups use AES-GCM and PBKDF2-HMAC-SHA256 with 600,000 iterations and a fresh salt. The backup password must contain at least 12 characters. Keep both the backup file and its password somewhere you can recover them. The pilot has no online password-recovery service.

New backups use **format 5**, including merchant category rules, import batches, provenance and account column mappings. Restoration accepts formats **1–5** and supplies empty metadata tables when an older format lacks them. Receipt photos are never included in new backups. Restoring a legacy backup keeps its financial/text records and receipt previews but does not restore original photos.

Uninstalling the app, clearing its storage or losing the device can remove local records and keys. Create a portable backup before destructive actions. Test restoration with fictional records before depending on it for recovery. Do not treat a database file copied from private storage or a CSV export as a substitute for the supported encrypted backup.

### Delete local records and recover unreadable data

**Delete local records** clears database records, including category rules and statement batches/mappings, plus stored receipt files, saved shop items, the selected account scope and any in-progress shopping list. Appearance preferences are separate from personal financial records. Save a portable backup first if you want to retain the data.

If YardMoney cannot open its database or encryption key, try **Retry** first. **Start over** requires typing `DELETE` and permanently removes the local database, its wrapped encryption key, stored receipt images and saved personal preferences. The app can then start empty and restore a portable backup through its normal data controls. Backups you saved elsewhere are not deleted; starting over does not recover unreadable records by itself.

Camera access is used for receipt capture; notifications are used for bill reminders; biometric support enables optional app authentication. Device/OS permissions and notification settings can affect these features. Do not publish receipts, balances, backup passwords or exported financial files in issue reports.

## Developer setup

### Toolchain

| Component | Project configuration |
| --- | --- |
| Language | Kotlin 2.3.20; Java/Kotlin bytecode target 17 |
| Android UI | Jetpack Compose; Compose BOM 2025.10.01; Material 3 |
| Android Gradle Plugin | 9.0.1 |
| Gradle | Wrapper 9.1.0, with distribution checksum |
| Verified Gradle runtime | Java 24 |
| Android SDK | Platform API 36 and build-tools 36.0.0 |
| Data | Room 2.8.4 and SQLCipher Android 4.19.1 |
| Code generation | KSP 2.3.11 |
| Receipt tools | CameraX 1.5.2; bundled ML Kit text recognition 16.0.1 |
| Device tests | AndroidX runner 1.7.0, JUnit extension 1.3.0, Espresso 3.7.0 |

Use the checked-in wrapper and dependency lockfiles. Java 24 is the verified runtime; the bytecode target of 17 does not mean the Gradle build has been validated with every Java 17 installation. Do not upgrade dependencies solely to match an IDE suggestion without checking compatibility and rerunning verification.

### Clone and open

```powershell
git clone https://github.com/geo-afk/YardMoney.git
Set-Location YardMoney
```

Open the repository root in an Android Studio version that supports AGP 9.0.1. Select a suitable Gradle JDK and install SDK platform 36 and build-tools 36.0.0 through SDK Manager. Allow the initial Gradle dependency download.

Configure the SDK through the IDE or an ignored root `local.properties` file. For example, replace this illustrative path with your own:

```properties
sdk.dir=C:/Users/YourName/AppData/Local/Android/Sdk
```

Alternatively, the Windows helper downloads checksum-verified official SDK archives into the project:

```powershell
.\scripts\bootstrap-sdk.ps1
```

The helper writes `local.properties` and installs the platform, build tools and ADB. It does not install an emulator/system image, change global settings or write license-acceptance records. If its pinned archives are no longer available, use Android Studio's SDK Manager and configure `local.properties` yourself.

### Windows command-line environment

Set `JAVA_HOME` to your actual Java 24 installation. The path below matches the environment used for project verification:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-24'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-home'
.\gradlew.bat --version
```

The SDK, cache directories, machine-specific settings and signing keys are excluded from version control. Android SDK/build dependency downloads need connectivity during setup; installed budgeting flows operate locally.

## Build and install from source

### Debug build

```powershell
.\gradlew.bat :app:assembleDebug --console=plain
```

The installable output is `app/build/outputs/apk/debug/app-debug.apk`. Connect an authorized device and install through Android Studio, or run:

```powershell
.\gradlew.bat :app:installDebug --console=plain
```

An update requires the same application ID and compatible signing certificate. A fresh machine may generate a different debug key; do not uninstall an existing installation holding real data merely to work around a signature mismatch. Back up and plan the transition first.

### Optimized release build

```powershell
.\gradlew.bat :app:assembleRelease --console=plain
```

Output: `app/build/outputs/apk/release/app-release-unsigned.apk`. R8 shrinking is enabled. Production signing, signed bundles, release credentials and store submission are not configured. Keep signing material outside Git.

### macOS and Linux

The wrapper can run without the Windows helper scripts. Configure a compatible Java runtime and Android SDK first, then use:

```bash
chmod +x gradlew
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:assembleRelease --console=plain
```

Windows is the verified development environment. These equivalent wrapper commands are provided for portability; they are not evidence of a completed macOS/Linux validation run.

## Testing and verification

### Build and check the debug APK

After configuring the Java and SDK environment above, run:

```powershell
.\gradlew.bat :app:assembleDebug :core:test :app:testDebugUnitTest :app:lintDebug --console=plain
```

This produces a signed development APK at `app/build/outputs/apk/debug/app-debug.apk` and runs host tests and debug lint. It does not execute device tests or assemble the optimized release. To verify the APK using build-tools 36.0.0, substitute your actual SDK directory:

```powershell
$sdkDirectory = 'C:\Users\YourName\AppData\Local\Android\Sdk'
& "$sdkDirectory\build-tools\36.0.0\apksigner.bat" verify --print-certs '.\app\build\outputs\apk\debug\app-debug.apk'
& "$sdkDirectory\build-tools\36.0.0\zipalign.exe" -c -P 16 4 '.\app\build\outputs\apk\debug\app-debug.apk'
```

### Full local verification

```powershell
.\scripts\verify.ps1
```

This runs core tests, app host tests, debug assembly, instrumentation APK assembly, debug lint and optimized unsigned release assembly. It compiles device tests but cannot execute them without a running Android device.

### Run device tests

Enable Developer options and USB debugging, use a data-capable cable, unlock the phone and approve the computer. Windows may require an OEM USB driver. For an emulator, create and start a virtual device in Android Studio's Device Manager.

With the project-local SDK:

```powershell
& '.\.tooling\android-sdk\platform-tools\adb.exe' devices
.\scripts\verify.ps1 -DeviceTests
```

If your SDK is elsewhere, use its `platform-tools/adb` instead. A connected target should show `device`; `unauthorized` means the phone still needs authorization. The script installs the app and test APK and runs the instrumentation suite. Use a dedicated test device or test profile and fictional records for manual work.

For a faster device-only rerun after configuring the environment:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest -PdeviceTestInstall=true --console=plain
```

### Explore with fictional data

Run `./scripts/install-demo.ps1` to build and install **YardMoney Demo**, a separate copy with six months of fictional records. Your normal YardMoney database stays separate. The fixture includes fictional transactions, receipts, goals, bills and shopping lists. See [demo installation](docs/demo.md) for setup, repeat runs and reset instructions.

### Evidence and reports

| Report | Generated location |
| --- | --- |
| Core tests | `core/build/reports/tests/test/index.html` |
| App host tests | `app/build/reports/tests/testDebugUnitTest/index.html` |
| Device tests | `app/build/reports/androidTests/connected/debug/index.html` |
| Android lint | `app/build/reports/lint-results-debug.html` |

Reports are generated locally and excluded from Git. Setup is described in [testing setup](docs/testing.md). Automated checks do not replace the [manual validation checklist](docs/manual-testing.md), including real receipts, authentication, notification delivery and additional device configurations.

## Architecture and source map

The project separates Android-specific storage/UI from independent financial and parsing logic. Compose screens interact with `AppModel` and the repository; the repository writes Room transactions and exposes snapshots; the core module supplies deterministic rules.

```text
YardMoney/
├── app/                       Android app, manifest, resources and device tests
│   ├── schemas/               Exported Room database schema
│   └── src/main/java/jm/yardmoney/
│       ├── ui/                Compose pages, forms, charts, appearance and motion
│       ├── data/              Entities, DAO, database and FinanceRepository
│       ├── receipts/          Image preparation and OCR processing
│       ├── security/          Private storage and portable backup
│       └── reminders/         Bill reminder scheduling
├── core/                      Money, budget, scheduling, parsing and crypto rules
├── docs/                      Build, demo and manual test instructions
├── scripts/                   Windows SDK bootstrap, demo installation and verification
├── tools/                     Dependency and isolated device verification
├── gradle/wrapper/            Reproducible Gradle launcher
├── app/gradle.lockfile         Android dependency locks
└── core/gradle.lockfile        Core dependency locks
```

The Android source is organized into smaller files:

- `CommonUi`, `SetupPage`, `FormHost` and `DataRecovery` contain shared controls and focused app flows.
- `ShopEditor`, `ShopItemRow` and `ShopDetail` separate shopping editing, rows and detail views.
- `PlanCalculations`, `FinancialSummary` and `CategoryLimitUsage` hold calculations used by charts and reports.
- `Models`, `ReceiptModels`, `UiModels`, `UiPreferences` and `ShopModels` hold data and UI types.
- `QuickAddParser`, `CategoryRuleMatcher`, `AlertTextParser` and `StatementCsv` provide Android-free capture/import logic with JVM tests.
- `QuickAddSheet`, `AlertCaptureSheet` and `StatementImportSheet` wire those suggestions to editable Compose forms; `StatementImportViewModel` retains in-memory review state.
- `CategoryRuleModels`, `StatementImportModels` and `AccountTypeModels` define the newer Room data. Rule, import and account-type reads have separate conflated invalidation flows combined into `FinanceSnapshot`.
- `Pardna`, `Lending`, `Investing`, `Policies`, `SavingsTargets` and `Schedules` hold the rules each account type implies, with no Android in them and JVM tests over each.
- `AccountTypes`, `AccountTermsEditors`, `HoldingEditors` and `AccountDetail` present those types; `GoalEditors` and `GoalProgress` present savings goals and their projections.
- `StatementText` reads a statement off a page into the same document a CSV produces; `StatementReader` renders a PDF or photograph and recognises it.
- `ChartStyle` keeps each charted section's own choice of mark; `SectionSwipe` moves between a page's sections.
- `Prefs` centralizes preference names, `JamaicaTime` supplies the Jamaica-time clock, and `UserMessages` maps failures to readable text.

Application ID: `jm.yardmoney`. Current Room schema version: 9; portable backup format: 9, with restore support for formats 1–9. The root project and repository are named `YardMoney`; changing a folder name does not change the Android application ID.

Navigation uses saveable Compose root destinations and dialogs. A `SaveableStateHolder` retains forms, the selected tab and supported scroll state across app lock/unlock. Back from another root tab returns to Home first, and the manifest opts in to predictive back. The implementation does not currently use Navigation Compose or Navigation 3. The root destinations are Home, Activity, Plan, Shop, More, Insights, Search and Accounts, of which five show in the bar at a time; Quick Add is a sheet reached from Home, not a destination. `MainActivity` uses `singleTop` and handles supported shares through `onNewIntent`; `LockSession` holds incoming intents until the unlocked app can process them.

## Financial and receipt rules

These invariants matter when contributing changes:

- Store money as integer minor units (`Long` JMD cents), not floating-point currency.
- Store allocation percentages in basis points; values must total 10,000, representing 100%.
- Distribute allocation rounding by largest remainder with deterministic tie-breaking so allocations sum exactly to income.
- Record transfers as paired account movements; never count them as income or ordinary expense activity.
- Use atomic database operations for related ledger changes and unique submission keys for retry safety.
- Keep protected balances outside the spendable pool and avoid counting commitments twice.
- An account whose type is money owed — a credit card, a loan — holds a negative balance while
  something is owed, and is shown as an amount owed rather than as a negative figure. Its type adds
  behaviour; it never introduces a second kind of money.
- A payment against a reservation records what was actually paid. More than was reserved releases
  only what was reserved, and the rest is ordinary spending, so nothing is counted twice. Less than
  was reserved leaves the remainder reserved unless the payment is explicitly the whole of it.
- A debt payment may settle its reservation from either leg, because it genuinely is both: the
  interest is spending and the principal is a movement into the account holding the debt. Bill
  payments stay spending and savings payments stay movements.
- A pardna's throws are an ordinary recurring payment, so Plan, Home, the due badges and the bill
  reminder cover them with no scheduling of their own. A throw is a transfer in, never spending.
- An investment or bond holding is worth what its owner last entered, shown with the date they
  entered it for. No price is ever fetched, and no projection stands in for one.
- Read a scanned statement's direction from its running balance, never from its description, and
  put a row whose balance does not move by its printed amount to the reviewer rather than importing
  it. A scan's columns are not remembered as an account's mapping.
- Do not credit typical pay automatically or confuse an opening balance with received income.
- Preserve receipt review and reconciliation before ledger posting; maintain duplicate acknowledgement and existing-expense linking.
- Treat price observations as historical evidence with branch/date/unit context, not guaranteed current retail prices.
- Validate imported backup data before committing restored records and retain authenticated-encryption checks.
- Keep share/paste/CSV capture behind app lock and require review before posting.
- Preserve import provenance, retry-safe submission keys, account movements and splits together in one transaction.
- Keep scanned photos temporary and exclude photos from portable backups and legacy restoration.

Changes to these rules need meaningful financial/recovery tests. Schema changes require a reviewed migration and updated exported schemas; this pilot does not authorize destructive migrations to discard user records.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| `JAVA_HOME` is missing or Gradle cannot start | Verify the installed JDK path and run the wrapper's `--version` command |
| SDK location is missing | Configure SDK Manager or write the correct ignored `local.properties` |
| API 36/build tools are missing | Install platform 36 and build-tools 36.0.0; do not commit the SDK |
| No device appears | Start the emulator or check the USB data cable, debugging setting and Windows OEM driver |
| ADB reports `unauthorized` | Unlock the phone and accept the debugging authorization |
| APK update reports incompatible signing | Verify the signing certificate; back up data before considering an installation transition |
| `InputManager.getInstance` fails in UI tests | Ensure current locked Espresso 3.7.0 dependencies are used; older Espresso caused this on the tested device |
| OCR misses receipt content | Retake with even lighting and better focus; review/correct output rather than posting it unchecked |
| Reminders do not appear | Check notification permission, OS notification settings and background restrictions; manual validation remains required |
| Screenshot is blank or blocked | Secure-window protection intentionally restricts ordinary app capture |
| Backup cannot be restored | Check the password and file integrity; do not overwrite real records while diagnosing |

For the renamed local workspace, reopen `YardMoney` in your IDE and verify the SDK path. The optional rename helper is for older folders named `Android App`; a fresh clone already has the correct name.

## Contributing and support

The repository is maintained under [geo-afk](https://github.com/geo-afk). Use [GitHub issues](https://github.com/geo-afk/YardMoney/issues) for reproducible bugs and feature requests. Include the app version, Android version, device, theme/text size if relevant, reproduction steps, expected behavior and actual behavior. Redact personal information from logs and examples.

For contributions:

1. Start from the latest `main` and create a focused branch.
2. Preserve the financial, review and encryption rules above.
3. Keep Kotlin changes consistent with the surrounding code and document user-visible behavior.
4. Run checks relevant to the change, including device tests when behavior depends on Android.
5. Open a pull request describing the problem, resulting behavior, validation and any remaining limits.

Do not commit signing keys, `.env` secrets, machine-specific SDK paths, personal databases, receipts, exported records, SDK binaries or build caches. Dependency locks, the Gradle wrapper and exported Room schemas belong in the repository.

For a security concern, avoid publishing personal data or exploitable details in a public issue. A dedicated private security-reporting channel has not yet been documented; that is a release-preparation task, not an available support promise.

## Documentation and references

| Document | Purpose |
| --- | --- |
| [Testing setup](docs/testing.md) | Configure local and device checks |
| [Manual testing](docs/manual-testing.md) | Camera, recovery, reminders and device checks |
| [Demo installation](docs/demo.md) | Run with fictional records in a separate app |

For Android tooling, see [Android Studio](https://developer.android.com/studio), [physical-device setup](https://developer.android.com/studio/run/device), [virtual-device setup](https://developer.android.com/studio/run/managing-avds) and [AndroidX Test release notes](https://developer.android.com/jetpack/androidx/releases/test).

## License

YardMoney is licensed under the [MIT License](LICENSE), copyright 2026 Geovanni Stewart. Preserve the license notice when distributing substantial portions of the project. Third-party components retain their respective licenses and notices.
