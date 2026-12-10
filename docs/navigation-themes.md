# Navigation, themes and Activity tabs

Implemented 22 October 2026.

- The bottom bar shows five tabs at a time. Up to ten can be pinned (all nine destinations, including Accounts); tabs six onward sit on a second page. The bar flips only after a deliberate sideways drag: it moves at 60% of the finger's speed and springs back unless pulled 30% of a page (about half the bar's width of finger travel) (or flicked hard), with a haptic tick at that point. An arrow with page dots at the end of the bar flips pages with one tap and is what TalkBack and keyboards use. The off-screen page is hidden from accessibility services. The bar opens on the page that holds the current tab. More remains available for Settings.
- Added Dracula, One Dark Pro, Midnight Dark, Nord, Tokyo Night and Rose Pine under Settings > Appearance. Each preset includes background, card and accent colors. Home and Plan honor these palettes. Choosing a custom accent or wallpaper colors switches a named preset to Dark.
- Replaced Activity's transaction-type chips with a single rounded segmented strip. Drag left/right to reveal filters without changing the selection; tap a filter to select it. Tabs retain accessible selection semantics and minimum 48 dp touch targets.

## Verification

All validation used the managed gradle_run.py wrapper and .tooling/gradlew-ui.cmd.

| Validation question | Result | Gradle tasks |
| --- | --- | --- |
| “Do navigation persistence and theme contrast tests pass, and does the app build?” | Passed | :app:testDebugUnitTest :app:assembleDebug :app:compileDebugAndroidTestKotlin |
| “Do all-shortcut navigation, draggable Activity tabs, and named themes work on the phone?” | Passed: 13 device tests on Pixel 8 Pro | :app:connectedDebugAndroidTest (NavigationCustomizationUiTest, ThemeUiTest, ActivityPlanDesignUiTest) |
| “Does the final normal APK build with unit tests and Android lint passing?” | Passed: 70 app unit tests, normal debug APK and lint | :app:assembleDebug :app:testDebugUnitTest :app:lintDebug |

Reviewed captured palettes in screenshots/navigation-themes. Screenshots use a test-only header, sample records and the phone's bold-text preference; the test header is separate from the app's normal inset-aware header. Actual financial data and phone appearance preferences were not changed.

The remaining compiler warning concerns the existing deprecated device-credential API in MainActivity; no new compilation or lint failure remains. git diff --check passed.

Normal application ID: jm.yardmoney. APK: app/build/outputs/apk/debug/app-debug.apk.
