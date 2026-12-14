# Separate demo installation

Run `powershell -ExecutionPolicy Bypass -File .\scripts\install-demo.ps1` with the SDK, Java and an authorized Android device configured as in the testing guide. Add `-Serial YOUR_DEVICE_SERIAL` when more than one target is connected. The script builds debug APKs with `-PdemoInstall=true`, installs them and opens YardMoney Demo.

The demo uses application ID `jm.yardmoney.demo`, its own encrypted database and a separate launcher label. The ordinary app remains `jm.yardmoney`. Builds without that Gradle property keep the ordinary package and AndroidJUnitRunner. The demo data installer resides only in the test APK, requires the demo package, and is not discovered as a regular test. It never writes dummy records into the ordinary application.

The fixture is relative to the current Jamaica date. It includes 180 days of two daily expenses, monthly salary and freelance income, cash/wallet funding, linked refunds, savings transfers and goal contributions, positive and negative adjustments, recurring bills, an overdue partially paid bill, debt and savings reservations, category limits, itemized fictional receipts with price observations, draft receipts and three shopping lists. The current period covers the last fourteen days. All names are visibly marked Demo.

Loading uses one database transaction through the same repository validation used by the application. A populated demo database is retained on rerun; there is no implicit reset. To start over, uninstall **YardMoney Demo** from the phone and rerun the script. Uninstalling that copy deletes only its own demo records.

## What the fixture covers

The loader installs one account of every kind the app accepts, with the terms that kind carries:
an emergency fund with a target, a credit card with its limit, dates and rate, a car loan part way
through its term, a pardna seven weeks into a twelve-hand cycle with two hands held, an investment
account holding one of every holding kind, a bond with its coupons and maturity, and an insurance
account with one policy of every type.

Alongside those it seeds both kinds of savings goal — an amount to reach, and a purchase goal with
items, one of them priced from a recorded receipt — a goal whose money sits in the pardna so its
throws count towards it, a recurring payment that varies and pays the loan down, and the payment
shapes the ordinary flows cannot reach: one paid over what was reserved, and one paid under and
settled at what was actually paid.

The loader refuses to finish if any kind, holding kind, policy type or goal kind is missing, so a
demo is never installed with a gap in it. Its summary line reports what it loaded.
