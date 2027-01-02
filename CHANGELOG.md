# Changelog

Όλες οι σημαντικές αλλαγές της εφαρμογής **Μέρα Πρώτη** (`gr.meraproti.app`) καταγράφονται εδώ.

## [Unreleased]

## [1.2.13] - 2027-01-02

- **Ελεγχόμενη πλοήγηση με sweep ημερών (`DayEntryScreen`):** Προστέθηκε οριζόντιο sweep για μετάβαση στην προηγούμενη/επόμενη ημέρα μέσω του κοινού `DayOneSweepGestures.kt` (dead zone `40.dp`, αναλογικό distance threshold `64–96.dp`, velocity threshold `450.dp/s`, λόγος κυριαρχίας `1.6x` και αποκλεισμός άκρων `24.dp` σε ένωση με `WindowInsets.systemGestures` για σεβασμό του edge-to-edge system back gesture). Λειτουργεί και σε `view_only` προβολή, απενεργοποιείται όταν είναι ανοιχτό το πληκτρολόγιο (IME) ή οποιοσδήποτε διάλογος, προστατεύει μη αποθηκευμένα drafts μέσω `requestNavigation`, σέβεται το όριο μελλοντικών ημερών και διατηρεί πάντα ορατά τα κουμπιά `<` / `>` / `←` (και σε `fontScale 1.5f`).
- **Ελεγχόμενη πλοήγηση με sweep μηνών (`CalendarScreen`):** Προστέθηκε οριζόντιο sweep στην κάρτα του ημερολογίου (`ClassicMonthlyCalendarCard`) με αυστηρό σεβασμό στο όριο του μήνα γέννησης (`canNavigatePreviousMonth` — χωρίς μετάβαση εκτός ιστορικού), απενεργοποίηση κατά τη λειτουργία πολλαπλής επιλογής ημερών ή όταν το ημερολόγιο δεν είναι ενεργό, και διατήρηση των κουμπιών `<` / `>` / «Σήμερα».
- **Κλείσιμο με swipe-down μόνο σε μη-καταστροφικές προεπισκοπήσεις:** Προστέθηκε κάθετο swipe-down (`PointerEventPass.Final`, dead zone `44.dp`, απόσταση `72.dp`, ταχύτητα `500.dp/s`, ενεργό μόνο στην κορυφή του scroll) αποκλειστικά στα overlays προεπισκόπησης κοινοποίησης (`SummaryShareDialog`, `DaySummaryShareFormatDialog`, `SummarySharePreviewDialog`, `ChartSharePreviewDialog`), χωρίς κανένα προσωρινό `.png` στο cache. Ρητές εξαιρέσεις: **κανένα** swipe-down σε dialogs εισαγωγής/επικύρωσης (`FeedingSlotDialog` με `ml > 500` ή διπλότυπη ώρα `HH:mm`), **κανένα** swipe-to-delete στα slots ταΐσματος, καμία παρεμβολή στα γραφήματα ή στα πεδία με `imePadding()`, και **κανένα** sweep για `view_only` ή εναλλαγή θέματος.
- **Έλεγχοι & έκδοση `1.2.13`:** Προστέθηκαν τα `SweepNavigationPolicyTest` και `V1213SweepNavigationUiTest` (μηδενικά `Thread.sleep`, ασφαλές Room teardown χωρίς disposable `ExecutorService`), ενημερώθηκαν τα `docs/MIGRATION_AND_RELEASE.md` και `docs/qa-checklist.md` (ουδέτερα λεκτικά), επιβεβαιώθηκαν `testDebugUnitTest`, `lintDebug`, `lintRelease`, `compileDebugAndroidTestKotlin`, έγκυρα workflow YAMLs, `7/7` προστατευμένα `res/drawable*` `SHA-256` και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.13` (`versionCode = 41`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.12...v1.2.13

## [1.2.12] - 2027-01-02

- **Λειτουργία Προβολής μόνο (`view_only`) στην οθόνη καταγραφής (`DayEntryScreen`):** Προστέθηκε προσβάσιμο κουμπί/σύμβολο προβολής μόνο στο top bar (`DAY_ENTRY_VIEW_ONLY_BUTTON_TAG`, touch target `48dp × 48dp`, `Role.Button` με ρητά TalkBack `contentDescription`/`stateDescription` ώστε να μην εισάγεται toggleable checkbox) και διακριτικό status banner (`DAY_ENTRY_VIEW_ONLY_BANNER_TAG`). Όταν είναι ενεργό το `view_only`, αποκρύπτονται/απενεργοποιούνται τα κουμπιά επεξεργασίας/διαγραφής και «Προσθήκη ταΐσματος», οι μετρητές πανών (`-`/`+`), τα πεδία βάρους/ύψους, τα κουμπιά καθαρισμού μετρήσεων και το top-bar checkmark αποθήκευσης (ενώ εμφανίζονται read-only οι αποθηκευμένες σημειώσεις ταϊσμάτων), με αμυντικά guards και στο `DayEntryViewModel` και διατήρηση της κατάστασης σε `SavedStateHandle` / `ActivityScenario.recreate()`. Παραμένουν ενεργές η πλοήγηση (`←`, `<`, `>`), η σύνοψη/κοινοποίηση και το scroll.
- **Μετονομασία κεφαλίδας ταϊσμάτων σε «Έναρξη ταΐσματος»:** Το label της ενότητας `FeedingSlotsSection` μετονομάστηκε από «Χρονικά διαστήματα ταΐσματος» σε **«Έναρξη ταΐσματος»** (διατηρώντας το badge πλήθους, τα `48dp` touch targets, το Snackbar «Διαγράφηκε τάισμα HH:mm · Αναίρεση» και αμετάβλητο το όνομα φύλλου `Χρονικά_Διαστήματα_Ταΐσματος` στα `.xlsx`/`.csv`/`.zip`).
- **Έλεγχοι & έκδοση `1.2.12`:** Προστέθηκαν `DayEntryViewOnlyTest`, `V1212ViewOnlyModeUiTest` και `dayEntryViewOnlyModeSurvivesActivityRecreate` (μηδενικά `Thread.sleep`, ασφαλές Room teardown χωρίς disposable `dbExecutor`), ενημερώθηκε το `EdgeToEdgeInsetsUiTest`, επιβεβαιώθηκαν `testDebugUnitTest`, `lintDebug`, `lintRelease`, `compileDebugAndroidTestKotlin`, έγκυρα workflow YAMLs, `7/7` προστατευμένα `res/drawable*` `SHA-256` και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.12` (`versionCode = 40`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.11...v1.2.12

## [1.2.11] - 2027-01-02

- **Σταθεροποίηση Room teardown & συγχρονισμού στα instrumented UI tests (Release #48):** Διορθώθηκε η ρίζα του crash `RejectedExecutionException` στο `androidx.room.TransactionExecutor.scheduleNext()` (που προέκυψε στο `V1210DuplicateFeedingTimeUiTest#newSlot_atDuplicateMinute_showsInlineTalkBackError_keepsDialogInput_andSavesOnFreeMinute` λόγω πρόωρου `dbExecutor.shutdown()` πριν το `database.close()`). Αφαιρέθηκε ο disposable per-test `ExecutorService` από τα `V1210DuplicateFeedingTimeUiTest`, `V126UiAndAccessibilityTest` και `DayEntrySmokeTest` (χρήση του default process-lifetime `ArchTaskExecutor` του Room), προστέθηκε `composeRule.runOnIdle { viewModelStore.clear() }` πριν το `database.close()`, και ενισχύθηκε ο ντετερμινιστικός συγχρονισμός σε `uiState` + `waitForIdle()` (μηδενικά `Thread.sleep`, ακέραια όλα τα assertions).
- **Διατήρηση προστασίας διπλότυπης ώρας ταΐσματος (`HH:mm`):** Παραμένει πλήρως ανέπαφος ο έλεγχος αποτροπής διπλότυπων ταϊσμάτων σε UI (`FeedingSlotDialog` inline error με TalkBack semantics) και domain/use case/Room `@Transaction` (self-exclusion κατά το edit, soft-delete/Undo Snackbar συμβατότητα, ανεξάρτητη αποθήκευση πάνας), καθώς το σφάλμα του Release #48 αφορούσε αποκλειστικά το teardown του executor στο test (όλα τα assertions του guard είχαν περάσει).
- **Έλεγχοι & έκδοση `1.2.11`:** Επαληθεύτηκαν `testDebugUnitTest`, `lintDebug`, `lintRelease`, `compileDebugAndroidTestKotlin`, έγκυρα workflow YAMLs, `7/7` προστατευμένα `res/drawable*` `SHA-256`, μηδενικά προσωπικά ονόματα και μηδενικά `Thread.sleep`, και αναβαθμίστηκε η έκδοση σε `1.2.11` (`versionCode = 39`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.9...v1.2.11

## [1.2.10] - 2027-01-02

- **Αποτροπή διπλότυπων ταϊσμάτων στην ίδια ακριβώς ώρα (`HH:mm`):** Προστέθηκε ενιαίος κανόνας σύγκρισης ώρας σε επίπεδο λεπτού (`DayOneValidator.toCanonicalMinuteOfDay`, `normalizeTimeMinutesOfDay`, `hasDuplicateSlotTime`, `validateNoDuplicateSlotTime`) και τυποποιημένη εξαίρεση `DuplicateFeedingSlotTimeException` με εξαίρεση του τρέχοντος slot κατά την επεξεργασία (`editingSlotId` / `id > 0L`) και εξαίρεση των soft-deleted tombstones (`deletedAtEpochMs IS NULL`).
- **Προστασία σε δύο επίπεδα & συμβατότητα Undo/πάνας:**
  1. **UI / Dialog (`DayEntryScreen` & `FeedingSlotDialog`):** Άμεσο inline error κάτω από τα πεδία ώρας (`FEEDING_SLOT_TIME_ERROR_TAG`) με TalkBack semantics (`LiveRegionMode.Polite`, `error`, `contentDescription`), διατήρηση του διαλόγου ανοιχτού και της εισόδου/τύπου/preset `ml`/σημείωσης, καθώς και αποτροπή επιλογής διπλότυπης ώρας στο `TimePicker`.
  2. **Domain / UseCase / Room `@Transaction`:** Σειριοποίηση μεταλλάξεων μέσω `Mutex` στο `ManageFeedingSlotUseCase` (`addSlot`, `updateSlot`, `restoreSlot`) και ατομικός έλεγχος ενεργών εγγραφών στο `DayOneDao` (`ensureDayAndInsertSlot` / `updateSlotAndSyncTotal`), χωρίς να επηρεάζονται το `meraproti-sync.json`, η επαναφορά `.zip`, η ανεξάρτητη αποθήκευση πάνας ή το Snackbar «Αναίρεση».
- **Έλεγχοι & έκδοση `1.2.10`:** Προστέθηκαν στοχευμένα unit & instrumented tests (`DuplicateFeedingSlotTimeTest`, `DayOneDaoRepositoryTest`, `V1210DuplicateFeedingTimeUiTest`) με μηδενικά `Thread.sleep`, ενημερώθηκε η τεκμηρίωση/KDoc (ουδέτερα λεκτικά, ευθυγράμμιση 4-job `release.yml`), επιβεβαιώθηκαν `7/7` προστατευμένα `res/drawable*` `SHA-256`, έγκυρα workflow YAMLs και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.10` (`versionCode = 38`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.9...v1.2.10

## [1.2.9] - 2027-01-02

- **Μετονομασία & διάσπαση του `GoogleSheetsSync` σε «Διαχείριση Δεδομένων»:** Τα αρχεία και οι τύποι μετονομάστηκαν και χωρίστηκαν σε σαφείς ευθύνες (`DataManagementScreen`, `DataManagementUiState`, `DataManagementViewModel`, `DataManagementSections`, `DataManagementResetDialogs`, `CloudSyncCard`, `CloudSyncCoordinator`, `SyncMergeEngine`, `ArchiveBackupManager`, `ArchiveBackupGateway`, `SpreadsheetExportFormatter`, `SpreadsheetHistoryUseCase`, πακέτα `ui.datamanagement` και `domain.spreadsheet`), διατηρώντας συμβατότητα παλαιών saved-state tokens (`"google_sheets_sync"` → `DayOneRoute.DataManagement`).
- **Καθαρισμός νεκρού/διπλότυπου κώδικα & ασφάλεια invariants:** Αφαιρέθηκαν το αχρησιμοποίητο `onExportFullBackupZip` και αχρησιμοποίητα imports, ενοποιήθηκε το ατομικό `tryStartWork()` (`compareAndSet` + `finally` release) σε όλες τις ασύγχρονες ενέργειες του ViewModel και εξήχθησαν κοινά helpers σφαλμάτων/συγχρονισμού/καθαρισμού. Διατηρήθηκαν ανέπαφα ο διαχωρισμός `meraproti-sync.json` από τα backup `.zip`, η εξαίρεση φωτογραφιών από sync, το `ON_RESUME` trigger (`60″` cooldown + single-flight guard + SHA-256 optimistic re-read + tombstones 90 ημερών), το Room schema (`v1`–`v7`), τα `res/drawable*` (7/7), ο κανόνας απαγόρευσης `ml` στον μητρικό θηλασμό και όλα τα `WindowInsets`.
- **Τεκμηρίωση & έλεγχοι `1.2.9`:** Ενημερώθηκαν τα `docs/MIGRATION_AND_RELEASE.md` (πλήρης πίνακας αντιστοίχισης `GoogleSheetsSync*` → νέα ονόματα και συμβατότητα route) και `docs/release.md`, προστέθηκε KDoc και inline σχόλια στα κρίσιμα invariants, επεκτάθηκαν τα `PreBirthNavigationAndStateSaverTest` (legacy route shim) και `DriveSyncInstrumentedTest` (επιβεβαίωση απουσίας φωτογραφιών και διαχωρισμού από `.zip`), επιβεβαιώθηκαν `7/7` προστατευμένα `SHA-256` drawables, έγκυρα workflow YAMLs και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.9` (`versionCode = 37`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.8...v1.2.9

## [1.2.8] - 2027-01-02

- **Οπτική συνοχή στη «Σύνοψη μήνα» (`CalendarScreen`):** Αντικαταστάθηκε η σκούρα πράσινη επιφάνεια στην κάρτα «Από προηγούμενη ζύγιση» (και ενοποιήθηκαν σε κοινό `MonthlyMeasurementSummaryCard` οι κάρτες βάρους/ύψους) με ουδέτερο/navy-slate surface, διακριτικό περίγραμμα `1 dp` και semantic χρώμα μόνο στο εικονίδιο μεταβολής, σε πλήρη αντιστοιχία με τα info banners της οθόνης καταγραφής σε light και dark theme.
- **Οπτική συνοχή στα γραφήματα (`TimeSeriesDetails`):** Το badge «Καταγεγραμμένη ζύγιση» / «Καταγεγραμμένη μέτρηση ύψους» χρησιμοποιεί πλέον το ίδιο ουδέτερο/navy-slate surface με διακριτικό περίγραμμα (`0.75 dp`), αφαιρώντας το τελευταίο βαρύ πράσινο badge.
- **Έλεγχοι & έκδοση `1.2.8`:** Προστέθηκαν unit και instrumented Compose UI tests (ουδέτερο surface/WCAG AAA αντίθεση για `MonthlySummaryCard`, απουσία βαριάς πράσινης κάρτας και ευκρίνεια σε light/dark, `fontScale 1.0f` & `1.5f`), επιβεβαιώθηκαν `7/7` προστατευμένα `res/drawable*` `SHA-256`, έγκυρα workflow YAMLs και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.8` (`versionCode = 36`).

**Full Changelog**: https://github.com/sgkouzias/MeraProti/compare/v1.2.7...v1.2.8

## [1.2.7] - 2027-01-02

- **Συμπαγής αρχική οθόνη (`WelcomeScreen`):** Μειώθηκε το κάθετο ύψος (πιο συμπαγές logo card `96–180 dp`, μικρότερα vertical gaps και κουμπιά ύψους `48–50 dp` χωρίς μείωση πλάτους) ώστε η επιλογή **«Διαχείριση Δεδομένων»** να παραμένει ορατή χωρίς υποχρεωτικό scroll σε κανονικό portrait (`fontScale 1.0f`), διατηρώντας `verticalScroll` ως ασφάλεια σε `fontScale 1.5f`, compact ύψος και landscape, καθώς και την ένδειξη «Τελευταίο τάισμα πριν από X» και τη συντόμευση «Τάισμα τώρα».
- **Οπτική συνοχή στην καταγραφή (`DayEntryScreen`):** Αντικαταστάθηκαν οι βαριές πράσινες επιφάνειες με ουδέτερα/navy-slate surfaces και διακριτικά περιγράμματα — στα banners προηγούμενης μέτρησης (βάρος/ύψος) και στα delta pills (`PreviousMeasurementInfoBanner` / `MeasurementDeltaBanner`), στο κυκλικό checkmark αποθήκευσης του top bar (ήπιο container/border σε αποθηκευμένη κατάσταση), στο badge μητρικού θηλασμού και στο banner επιβεβαίωσης αποθήκευσης (όπου το πράσινο διατηρείται μόνο ως διακριτικό semantic accent σε εικονίδιο/border).
- **Καθαρισμός κώδικα & ευθυγράμμιση τεκμηρίωσης:** Ενοποιήθηκαν τα κοινά components μέτρησης (`DayEntryMeasurementComponents.kt`), αφαιρέθηκαν αποδεδειγμένα αχρησιμοποίητα imports και wrappers (`renderDaySummaryCardBitmap`, `GreekFormatters.formatHeightSignedDelta`/`formatHeightDeltaCompact`), αντικαταστάθηκε ο έλεγχος `luminance()` με `MaterialTheme.dayOneColors.isDark`, προστέθηκαν σύντομα σχόλια invariants (insets/vertical budget/banner contrast) και ευθυγραμμίστηκε το `SECURITY.md` με τη 4-job σειρά του `release.yml`.
- **Έλεγχοι & έκδοση `1.2.7`:** Προστέθηκαν/ενημερώθηκαν unit & instrumented UI tests (ορατότητα «Διαχείρισης Δεδομένων» χωρίς scroll σε `fontScale 1.0f`, `fontScale 1.5f`/landscape χωρίς αποκοπή, WCAG αντίθεση και απουσία βαριάς πράσινης κάρτας στα banners/checkmark), επιβεβαιώθηκαν `7/7` προστατευμένα `res/drawable*` `SHA-256` και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.7` (`versionCode = 35`).

## [1.2.6] - 2027-01-01

- **Πάνες χωρίς checkboxes & ανεξάρτητη αποθήκευση (P0):** Αφαιρέθηκαν τα checkboxes δίπλα από Ούρηση/Κένωση (η κατάσταση προκύπτει πλέον αποκλειστικά από `count > 0`, διατηρώντας τη μονογραμμή ειδοποίηση κενώσεων σε `LocalDate`) και αποσυνδέθηκε η άμεση αποθήκευση πάνας από τα drafts βάρους/ύψους στο `DayEntryViewModel`, ώστε άκυρο draft να μη μπλοκάρει ποτέ την αποθήκευση πάνας και κάθε αποτυχία να εμφανίζει σαφές μήνυμα σφάλματος χωρίς ψευδή count.
- **Πλοήγηση λογοτύπου, Undo διαγραφής ταΐσματος & προσβασιμότητα (P0):** Το πάτημα στο λογότυπο «Μέρα Πρώτη» στην οθόνη του μήνα οδηγεί πλέον στην αρχική οθόνη (`Welcome`) αντί για το προφίλ νεογνού (με διατήρηση της διαχείρισης δεδομένων κάτω από το προφίλ νεογνού), η διαγραφή feeding slot προσφέρει άμεσο Snackbar «Διαγράφηκε τάισμα HH:mm» με «Αναίρεση» χωρίς dialog επιβεβαίωσης, αυξήθηκαν τα touch targets σε `>= 48dp × 48dp`, προστέθηκαν TalkBack `Role.Button` / `onClickLabel` στα κελιά ημερολογίου και inline validation (`ml > 500`) χωρίς κλείσιμο διαλόγου ή απώλεια εισόδου.
- **Νυχτερινή καθημερινότητα & γέφυρα `BrandNavy` / `BrandGold` (P1):** Προστέθηκαν στην εισαγωγική οθόνη η ένδειξη «Τελευταίο τάισμα πριν από X» και η άμεση συντόμευση «Τάισμα τώρα», default τύπος ταΐσματος από την τελευταία καταχώρηση, preset chips `30 / 60 / 90 / 120 ml` (μόνο για Συμπλήρωμα/Μικτό, με απαγόρευση `ml` στον μητρικό θηλασμό), επιμονή του theme toggle σε cold start (`DataStore`) και ενοποιημένα `BrandNavy`/`BrandGold` tokens στα βασικά dark-mode CTAs.
- **Έλεγχοι & έκδοση `1.2.6`:** Προστέθηκαν/ενημερώθηκαν στοχευμένα unit & instrumented UI tests (αφαίρεση checkboxes, ανεξάρτητη αποθήκευση πάνας, πλοήγηση λογοτύπου προς αρχική, Snackbar αναίρεσης, TalkBack click action, inline validation, preset chips και επιμονή θέματος), επιβεβαιώθηκαν `7/7` προστατευμένα `res/drawable*` `SHA-256` και μηδενικά προσωπικά ονόματα, και αναβαθμίστηκε η έκδοση σε `1.2.6` (`versionCode = 34`).

## [1.2.5] - 2027-01-01

- **Android 15 / SDK 35 edge-to-edge & system insets:** Ενοποιήθηκαν τα κοινά `dayOneSafeSystemWindowInsets()` και `dayOneBottomBarWindowInsets()`, αφαιρέθηκε το διπλό bottom inset padding στο `WelcomeScreen` (με αφαίρεση insets από το `resolveWelcomeLayoutMetrics`) και προστέθηκε `consumeWindowInsets(WindowInsets.navigationBars)` πριν από το `imePadding()` στο `DayEntryRecordAlertsHost`.
- **Scrollable dialogs σε landscape & `fontScale 1.5f`:** Προστέθηκε `verticalScroll` στα `DatePickerDialog`, `TimePicker`, reset/cleanup dialogs και `DaySummaryShareFormatDialog`, καθώς και `weight(1f, fill = false)` στην κάρτα προεπισκόπησης του `SummaryShareDialog`.
- **Καθαρισμός, tests & έκδοση `1.2.5`:** Ενοποιήθηκαν το κοινό `StrictJson.kt` (RFC 8259 / strict UTF-8) και ο formatter `formatSheetDateTime`, επεκτάθηκαν τα edge-to-edge και `ActivityScenario.recreate()` UI tests (με `useUnmergedTree = true` και CI `<failure>`/`<error>` reporting), και αναβαθμίστηκε η έκδοση σε `1.2.5` (`versionCode = 33`).

## [1.2.4] - 2027-01-01

- **Ανανέωση παλέτας & επίπεδου στυλ εισαγωγικής οθόνης:** Τα 4 κουμπιά της αρχικής οθόνης ενοποιήθηκαν σε επίπεδο navy-and-gold στυλ (κύρια δράση `#205694` με περίγραμμα `#F1A336` και δευτερεύουσες `#1B4B7C` με περίγραμμα `#D7AA59`, χρυσά εικονίδια και λευκή τυπογραφία υψηλής αντίθεσης), διατηρώντας το responsive λογότυπο, τα `WindowInsets`, το scroll και τη διατήρηση κατάστασης.
- **Καθαρισμός & τεκμηρίωση:** Αφαιρέθηκαν οι ξεπερασμένοι button helpers, hardcoded χρωματικές τιμές και αχρησιμοποίητα imports από το `WelcomeScreen.kt`, προστέθηκαν τεκμηριωμένα palette tokens στο `Color.kt` και επιβεβαιώθηκε συνέπεια σε `README.md`, `PRIVACY_POLICY.md`, `SECURITY.md` και `docs/`.
- **Έλεγχοι & έκδοση `1.2.4`:** Προστέθηκαν/ενημερώθηκαν unit & Compose UI / `ActivityScenario.recreate()` tests (4 κουμπιά, λογότυπο, `fontScale 1.5f`, compact ύψος, WCAG αντίθεση), επιβεβαιώθηκαν πανομοιότυπα `SHA-256` checksums για `res/drawable*` και αναβαθμίστηκε η έκδοση σε `1.2.4` (`versionCode = 32`).

## [1.2.3] - 2026-12-31

- **Responsive εισαγωγική οθόνη:** Αντικαταστάθηκε το σταθερό ύψος της κάρτας λογοτύπου με αναλογικά όρια (`heightIn` / `ContentScale.Fit`), `systemBarsPadding()`, `navigationBarsPadding()`, `verticalScroll` και δυναμικό spacing ώστε να προβάλλεται ολόκληρο το λογότυπο χωρίς αποκοπή σε μικρές, κανονικές και landscape οθόνες.
- **Ευδιάκριτα `OutlinedButton` στις δευτερεύουσες ενέργειες:** Τα **«Στοιχεία νεογνού»** και **«Διαχείριση Δεδομένων»** μετατράπηκαν σε `OutlinedButton` (`minHeight = 48.dp`, λεπτό περίγραμμα, ελαφρύ `containerColor`, χωρίς `Ellipsis`), διατηρώντας καθαρή οπτική ιεραρχία κάτω από τα *«Μηνιαίο ημερολόγιο»* και *«Σημερινή καταγραφή»*.
- **Καθαρισμός & ευθυγράμμιση τεκμηρίωσης:** Αφαιρέθηκε κάθε προσωπικό όνομα από `CHANGELOG.md`, release notes και tests, αφαιρέθηκε περιττός/νεκρός κώδικας και ευθυγραμμίστηκαν τα `PRIVACY_POLICY.md`, `SECURITY.md`, `docs/MIGRATION_AND_RELEASE.md` και `docs/qa-checklist.md`.
- **Έλεγχοι & έκδοση `1.2.3`:** Προστέθηκαν unit και Compose UI / `ActivityScenario.recreate()` tests (compact ύψος, `fontScale 1.5f`, landscape), επιβεβαιώθηκαν πανομοιότυπα `SHA-256` checksums για `res/drawable*` και αναβαθμίστηκε η έκδοση σε `1.2.3` (`versionCode = 31`).

## [1.2.2] - 2026-12-31

- **`ON_RESUME` συγχρονισμός γονέων με κοινό cooldown:** Προστέθηκε `Lifecycle.Event.ON_RESUME` trigger μέσω `LocalLifecycleOwner` / `LifecycleEventObserver` (με καθαρό `onDispose`), ώστε η επιστροφή από το background χωρίς `Activity.recreate()` να ελέγχει για αλλαγές στο `meraproti-sync.json`, με το ίδιο cooldown εισόδου (`60″`), single-flight guard (`isSyncing`), σεβασμό offline/SAF αδειών, optimistic re-read (SHA-256) και merge ανά `UUID` / `revision` / `deviceId` / `deletedAt` (90 ημερών).
- **«Διαχείριση Δεδομένων» & 4 εικονίδια στο top bar του μήνα:** Προστέθηκε κουμπί **«Διαχείριση Δεδομένων»** στην αρχική οθόνη ακριβώς κάτω από τα «Στοιχεία νεογνού» και 4ο εικονίδιο πρόσβασης στο top bar του μήνα (με αναλλοίωτα `22.dp` glyphs, σαφή ελληνικά `contentDescription` και συμπαγές spacing/padding ώστε *«Μέρα Πρώτη»* και *«Ημερολόγιο νεογνού»* να μη κόβονται σε `fontScale 1.5f` ή περιστροφή), συγκεντρώνοντας εκεί τις λειτουργίες εξαγωγής, backup ZIP, SAF sync και επαναφοράς χωρίς αλλαγή routes/deep links.
- **Έλεγχοι & έκδοση `1.2.2`:** Προστέθηκαν unit & Compose UI tests (`ON_RESUME` cooldown/single-flight/dispose, αποτροπή διπλού sync σε `recreate`, πλοήγηση στη «Διαχείριση Δεδομένων», μηδενική αποκοπή top bar σε `320.dp`/`360.dp`, `fontScale 1.5f` και landscape), επαληθεύτηκαν πανομοιότυπα `SHA-256` checksums για `res/drawable*`, και αναβαθμίστηκε η έκδοση σε `1.2.2` (`versionCode = 30`).

## [1.2.1] - 2026-12-30

- **Διόρθωση αποκοπών στην κάρτα «Συγχρονισμός γονέων»:** Αφαιρέθηκε το σκληρό `maxLines = 1` / `Ellipsis` από τίτλο (`Συγχρονισμός γονέων`) και υπότιτλο κατάστασης (`maxLines = 2`), ενώ τα κουμπιά δράσης προσαρμόζονται δυναμικά (`BoxWithConstraints`, `heightIn(min = 48.dp)`) ώστε να μη κόβονται σε portrait, `fontScale 1.5f` και landscape.
- **Διόρθωση διαλόγου «Προαιρετικός συγχρονισμός γονέων»:** Συντομεύτηκε η ετικέτα σε *«Δημιουργία νέου αρχείου»* με φυσικό wrap έως 2 γραμμές (χωρίς `...`) και προστέθηκε `verticalScroll` στο σώμα του διαλόγου ώστε το *«Άκυρο»* να παραμένει πάντα ορατό και ανεμπόδιστο.
- **Έλεγχοι & έκδοση `1.2.1`:** Προστέθηκαν Compose UI tests μηδενικής αποκοπής (`GetTextLayoutResult` σε `320.dp`, `fontScale 1.5f`, landscape και `ActivityScenario.recreate()`), διατηρήθηκαν ανέπαφα `res/drawable*`, sync/backup λογική και Room schema, και αναβαθμίστηκε η έκδοση σε `1.2.1` (`versionCode = 29`).

## [1.2.0] - 2026-12-30

- **Προαιρετικός συγχρονισμός γονέων (Google Drive SAF):** Προστέθηκε opt-in συγχρονισμός ανά καταχώριση μέσω κοινόχρηστου `meraproti-sync.json` (default OFF, χωρίς server/λογαριασμό, εντελώς ξεχωριστό από το `.zip` backup και χωρίς φωτογραφίες), με `SyncSnapshotCodec` (αυστηρή επικύρωση JSON & καθαρισμός `ml` σε εγγραφές `breast`), ντετερμινιστικό merge `(UUID, revision, deviceId)` και tombstones 90 ημερών.
- **Ασφαλής κύκλος συγχρονισμού & Room `v6 → v7`:** Προστέθηκε ρητό migration `MIGRATION_6_7` (χωρίς destructive fallback), **optimistic re-read (SHA-256)** πριν από κάθε εγγραφή στο Drive, αυτόματο τοπικό `.zip` backup πριν το πρώτο merge, διάλογος σύγκρουσης *«Ποιο προφίλ κρατάμε;»* ανθεκτικός στην περιστροφή, cooldown εισόδου (60″) και debounce μεταβολών (15″).
- **Ορατότητα, ανάκτηση σφαλμάτων & ιδιωτικότητα:** Νέα κάρτα ρυθμίσεων συγχρονισμού, διάλογος ενημέρωσης plaintext αποθήκευσης, διακριτική ένδειξη *«Δεν συγχρονίστηκε»* στο ημερολόγιο σε offline/ανάκληση άδειας/φθαρμένο αρχείο (χωρίς απώλεια τοπικών δεδομένων), και ενημερωμένα `README.md`, `PRIVACY_POLICY.md`, `SECURITY.md` και `docs/`.
- **Έλεγχοι & έκδοση `1.2.0`:** Προστέθηκαν unit & instrumented tests (σενάρια Α/Β, ταυτόχρονη εγγραφή, tombstones, corrupt file, ανάκληση άδειας, σύγκρουση προφίλ, Room `v6 → v7`), διατηρήθηκαν ανέπαφα `res/drawable*` και όλοι οι κανόνες, και αναβαθμίστηκε η έκδοση σε `1.2.0` (`versionCode = 28`).

## [1.1.16] - 2026-12-30

- **Καθαρισμός κώδικα & ενοποίηση helpers:** Αφαιρέθηκε νεκρός κώδικας (`countMixedFeedingsInSlots`, `observeBabyProfileWithBirthWeight`, `R.string.app_subtitle`), ενοποιήθηκαν ο formatter `BACKUP_TIMESTAMP_SECONDS_FORMATTER`, το scaling/JPEG store (`AndroidBabyPhotoStore`) και τα κοινά canvas/header helpers των καρτών PNG (`ShareCardCanvasUtils.kt`), και διορθώθηκε το lint `ModifierParameter` στο `DayOneConfirmIconButton`.
- **Σαφέστερη διατύπωση ένδειξης κενώσεων:** Η μονογραμμή, μη-δεσμευτική ένδειξη κενώσεων (`LocalDate`) διατυπώνεται πλέον ως *«Χωρίς καταγραφή κένωσης: N ημέρες»* (ενικός *«1 ημέρα»*), αποτυπώνοντας ξεκάθαρα ότι βασίζεται αποκλειστικά στις καταγραφές και δεν αποτελεί ιατρική συμβουλή ή διάγνωση.
- **Ευθυγράμμιση τεκμηρίωσης & ετοιμότητας Play:** Ενημερώθηκαν τα `README.md` (νέο Local Data feature graphic, διατύπωση «offline-first», σημείωση μη-ιατρικής φύσης), `docs/release.md`, `docs/MIGRATION_AND_RELEASE.md`, `SECURITY.md` (με παραπομπή στο δημόσιο `PRIVACY_POLICY.md` και `app-release.aab`) και `docs/qa-checklist.md` (ρητή σήμανση ως επαναχρησιμοποιήσιμο πρότυπο αναφοράς).
- **Έλεγχοι & έκδοση `1.1.16`:** Επαληθεύτηκαν unit/lint/instrumented tests (photo store, share cards, `CalendarCellMixedFeedingsUiTest`, `ActivityScenario.recreate()`, ένδειξη κενώσεων σε `fontScale 1.5f` και landscape), διατηρήθηκαν ανέπαφα Room schema/migrations και `res/drawable*`, και αναβαθμίστηκε η έκδοση σε `1.1.16` (`versionCode = 27`).

## [1.1.15] - 2026-12-29

- **Μονογραμμή προειδοποίηση κενώσεων σε ημερολογιακές ημέρες (`LocalDate`):** Στην οθόνη καταχώρησης εμφανίζεται ήπια, μη-δεσμευτική προειδοποίηση όταν έχουν περάσει `2+` ημερολογιακές ημέρες χωρίς καταγεγραμμένη κένωση (`Χωρίς κένωση N ημέρες`), με fallback στην ημερομηνία γέννησης (`dob`) και ασφάλεια σε backdated καταχωρήσεις (χωρίς ωριαίο υπολογισμό).
- **Συμπαγές warning banner & αντίθεση light/dark:** Νέα semantic warning tokens υψηλής αντίθεσης (WCAG AAA) και `AutoSizeSingleLineText` (`maxLines = 1`, `softWrap = false`) ώστε το κείμενο να μένει σε μία γραμμή χωρίς clipping σε portrait, `fontScale 1.5f` και landscape, ενώ εξαφανίζεται άμεσα μόλις καταχωρηθεί κένωση `> 0`.
- **Διατήρηση state & προστατευμένων πόρων:** Πλήρης διατήρηση της προειδοποίησης στην περιστροφή (`SavedStateHandle` / `rememberSaveable`), χωρίς καμία αλλαγή στο Room schema/migrations, στα εικονίδια θηλασμού ή στα security/CI gates.
- **Έλεγχοι & έκδοση:** Προστέθηκαν unit και instrumented tests (`LocalDate` edge cases, `fontScale 1.5f`, landscape, `ActivityScenario.recreate()`) και αναβαθμίστηκε η έκδοση σε `1.1.15` (`versionCode = 26`).

## [1.1.14] - 2026-12-28

- **Απαγόρευση `ml` στον μητρικό θηλασμό (`breast`):** Στον διάλογο καταχώρησης/επεξεργασίας το πεδίο `ml` αποκρύπτεται και καθαρίζεται (με `rememberSaveable` προστασία στην περιστροφή) συνοδευόμενο από σύντομη επεξήγηση, ενώ εφαρμόζονται guards και sanitization σε ViewModel, domain validator, use cases, repository και imports.
- **Συμβατότητα παλαιών εγγραφών & προσχέδιο `v1.2.0`:** Τυχόν παλαιότερες εγγραφές μητρικού θηλασμού με `ml` αποτυπώνονται και αθροίζονται με ασφάλεια (`amountMl = null` στο mapping, `0 ml` σε exports/UI) χωρίς crash, ενώ ενημερώθηκαν ο validator backup `.zip`/CSV/XLSX και η τεκμηρίωση του μελλοντικού snapshot import (`v1.2.0`).
- **Κλείσιμο εκκρεμοτήτων διάταξης στο Γράφημα:** Επαληθεύονται και θωρακίζονται η τριγραμμή κεφαλίδα (`Γράφημα` / περίοδος / ηλικία), η ξεχωριστή γραμμή ηλικίας στην κάρτα επιλεγμένης μέτρησης, οι 3 κάρτες στατιστικών (`tnum`, `IntrinsicSize.Max`, `TextAutoSize` σε portrait, `fontScale 1.5f`, landscape και μεγάλες τιμές `ml/θηλ.`) και η ευθυγράμμιση Y-axis / markers.
- **Στοχευμένος καθαρισμός & KDoc τεκμηρίωση:** Ενοποιήθηκαν τα κοινά `FeedingSlot` `ml`/sanitization helpers, το `GreekFormatters.formatDateRange` (live chart & PNG export) και ο κλάδος `computeStats`, βελτιώθηκε το `AnimatedContent` key στην κάρτα επιλεγμένης μέτρησης και ενημερώθηκαν τα KDoc, `README.md`, `SECURITY.md` και `docs/MIGRATION_AND_RELEASE.md`.

## [1.1.13] - 2026-12-27

- **Ξεχωριστή γραμμή ηλικίας στην κάρτα επιλεγμένης μέτρησης:** Στην οθόνη Γράφημα η ηλικία/διάρκεια (π.χ. `3 εβδ. 3 ημ.`) εμφανίζεται πλέον σε δική της γραμμή κάτω από την πλήρη ημερομηνία (`27 Δεκεμβρίου 2026`), ώστε να μη μένουν ποτέ ορφανά τα `εβδ.` / `ημ.` δίπλα στην ημερομηνία ή στο κουμπί «Επεξεργασία».
- **Επιβεβαίωση 3-γραμμής κεφαλίδας, στατιστικών & διαγράμματος:** Διατηρούνται και επαληθεύονται με tests η τριγραμμή κεφαλίδα (`Γράφημα` / περίοδος / ηλικία), οι 3 κάρτες στατιστικών (`tnum`, `IntrinsicSize.Max`, `TextAutoSize`) και η ευθυγράμμιση Y-axis / markers σε portrait, `fontScale 1.5f` και landscape.
- **Καθαρισμός redundant code:** Ενοποιήθηκε ο έλεγχος `TimeSeriesUiState.canShiftPreviousMonth` με το κοινό `resolveMinNavigableMonth` και αφαιρέθηκαν αχρησιμοποίητα imports στα `TimeSeriesDetails.kt` και `FutureGuardAndMandatoryDobTest.kt`.
- **Βελτίωση KDoc τεκμηρίωσης:** Προστέθηκε τεκμηρίωση invariants στα `SelectedDayDetailCard` (διάταξη ημερομηνίας/ηλικίας) και `TimeSeriesViewModel` (`SavedStateHandle` & pre-birth `YearMonth` clamp).

## [1.1.12] - 2026-12-27

- **Τριγραμμή κεφαλίδα στην οθόνη Γράφημα:** Ο τίτλος (`Γράφημα`), η περίοδος ημερομηνιών (π.χ. `21/12–27/12/2026`) και η ηλικία/διάρκεια (π.χ. `2 εβδ. 4 ημ. – 3 εβδ. 3 ημ.`) προβάλλονται πλέον σε 3 ξεχωριστές γραμμές με `AutoSizeSingleLineText`, χωρίς wrap εντός των μονάδων (`εβδ.` / `ημ.`) και με καθαρή απόσταση από τα εικονίδια πίσω/κοινοποίησης.
- **Επιβεβαίωση layout & ευθυγράμμισης σε `fontScale 1.5f` και landscape:** Διατηρούνται και ελέγχονται με νέα tests η αποφυγή `...` στην κάρτα επιλεγμένης μέτρησης, οι 3 στήλες στατιστικών (`tnum`, `IntrinsicSize.Max`, `TextAutoSize`) και η ακριβής ευθυγράμμιση Y-axis / markers.
- **Καθαρισμός redundant code & cache:** Ενοποιήθηκαν ο υπολογισμός Y-axis συντεταγμένης (`valueToChartY` κοινό με το `ChartShareCardRenderer`), τα chart legends και τα badge chips, επαναχρησιμοποιήθηκαν οι μετρήσεις `measuredYLabels` ανά frame και αφαιρέθηκαν 3 αχρησιμοποίητα imports.
- **Εμπλουτισμός KDoc τεκμηρίωσης:** Προστέθηκε τεκμηρίωση invariants για τον υπολογισμό ηλικίας/DOB, το `YearMonth` pre-birth clamp, την αποκατάσταση πλοήγησης με `rememberSaveable` και τις συντεταγμένες/κεφαλίδα του γραφήματος.

## [1.1.11] - 2026-12-27

- **Διόρθωση υπότιτλου κορυφής στο Γράφημα:** Συμπαγής μορφή εύρους ημερομηνιών/ηλικίας με `Modifier.weight(1f)`, `TextAutoSize`, δυναμικό ύψος κεφαλίδας και ασφαλές `maxLines = 2`, ώστε να μην αποκόπτεται πριν από το κουμπί κοινοποίησης.
- **Καθαρή διάταξη κάρτας επιλεγμένης μέτρησης:** Η ημερομηνία (με ηλικία) και η τιμή καταλαμβάνουν πλέον όλο το πλάτος της κάρτας χωρίς `...`, ενώ το badge μέτρησης και το κουμπί «Επεξεργασία» οργανώνονται σε responsive `FlowRow`.
- **Βελτίωση καρτών στατιστικών (3 στήλες):** Προσαρμοσμένα paddings, `horizontalArrangement`, tabular numerals (`tnum`), ενιαίο ύψος (`IntrinsicSize.Max` + `includeFontPadding = false`) και `TextAutoSize` ώστε οι τιμές (`g`) και οι ετικέτες να μην κόβονται σε portrait, `fontScale 1.5f` και landscape.
- **Ακρίβεια κλιμάκωσης & markers διαγράμματος βάρους:** Τα διαστήματα του Y-axis ευθυγραμμίζονται σε ακριβή πολλαπλάσια `50 g` χωρίς σφάλματα στρογγυλοποίησης, με δυναμικά margins για μεγάλο `fontScale` και οριζόντιο οδηγό αναφοράς για το επιλεγμένο σημείο.

## [1.1.10] - 2026-12-27

- **Φραγή πλοήγησης πριν από τον μήνα γέννησης:** Απενεργοποιείται η μετάβαση σε προηγούμενο μήνα όταν προβάλλεται ο μήνας γέννησης (`YearMonth.from(dob)`), με αυστηρό guard/clamp και στο ViewModel (τόσο στο μηνιαίο ημερολόγιο όσο και στα γραφήματα, συμπεριλαμβανομένων state restoration και αλλαγής DOB).
- **Διατήρηση οθόνης & κατάστασης στην περιστροφή:** Το navigation back stack, το θέμα, ο επιλεγμένος μήνας/ημέρα, οι επιλογές και τα ανοιχτά dialogs διατηρούνται πλέον σε αλλαγή προσανατολισμού (`rememberSaveable` / `SavedStateHandle`) χωρίς επιστροφή στην αρχική οθόνη και χωρίς κλείδωμα portrait.
- **Καλύτερη αντίθεση `ml/θηλ.` στο μηνιαίο ημερολόγιο:** Αντικαταστάθηκε το μωβ χρώμα χαμηλής αντίθεσης με νέα semantic tokens υψηλής αντίθεσης (`#7F1D42` σε light mode, `#F8B0C4` σε dark mode) και bold αριθμό, ώστε η ένδειξη να παραμένει ευανάγνωστη χωρίς σύγκρουση με βάρος, ύψος ή ηλικία.

## [1.1.9] - 2026-12-26

- **Συμπαγές ύψος κελιών μηνιαίου ημερολογίου:** Αντικαταστάθηκε το σταθερό υπερβολικό ύψος γραμμής με δυναμικό ύψος ανά εβδομάδα βάσει περιεχομένου (`IntrinsicSize.Min` + ελάχιστο touch target), αφαιρώντας την κενή «ουρά» κάτω από τις μετρήσεις και το περιττό κατακόρυφο τέντωμα στο selection border.
- **Πυκνότερη τυπογραφία & διάκενα κελιών:** Μειώθηκαν τα vertical paddings, τα `lineHeight` και τα κενά μεταξύ των γραμμών (`ημ. X`, θηλασμοί, `ml`, `ml/θηλ.`, βάρος, ύψος) με σταθερή ευθυγράμμιση κορυφής σε όλες τις ημέρες της εβδομάδας.
- **Ασφαλής κλιμάκωση σε μεγάλο `fontScale` & landscape:** Προστέθηκε clamp του `fontScale` εντός του 7-στήλου grid σε συνδυασμό με `TextAutoSize`, `maxLines = 1` και `softWrap = false`, ώστε να αποφεύγονται overlap και αποκοπές σε `1.3x`–`1.5x`, landscape και tablet.

## [1.1.8] - 2026-12-26

- **Ύψος στα κελιά του μηνιαίου ημερολογίου:** Προβάλλεται πλέον η καταγεγραμμένη μέτρηση ύψους (μήκους) απευθείας μέσα στο κελί της ημέρας που καταχωρήθηκε, ενώ ημέρες χωρίς μέτρηση (ή μόνο με μεταφερόμενη τιμή) παραμένουν καθαρές χωρίς παύλα ή placeholder.
- **Ενιαία μορφοποίηση `cm` / `m`:** Τιμές κάτω από `100 cm` εμφανίζονται ως ακέραιος αριθμός σε `cm` (π.χ. `52 cm`), ενώ από `100 cm` και άνω σε μέτρα με 2 δεκαδικά ψηφία (π.χ. `1,00 m`, `1,05 m`).
- **Υψηλή αντίθεση & adaptive διάταξη:** Χρήση του διακριτού semantic color token ύψους (`#2F528F` σε light mode, `#9AB8EC` σε dark mode, WCAG AA ≥ 4,5:1) με `TextAutoSize` / `fontScale` κλιμάκωση χωρίς overlap ή αποκοπή σε portrait, landscape και tablet.

## [1.1.7] - 2026-12-26

- **Καταγραφή ύψους (μήκους):** Προστέθηκε πεδίο μέτρησης ύψους ανά ημέρα με ασφαλή αποθήκευση σε χιλιοστά (`Room migration v5 → v6` χωρίς απώλεια ιστορικού), μεταφορά προηγούμενης μέτρησης και φραγή μελλοντικών ημερομηνιών.
- **Ενιαία μορφοποίηση `cm` / `m`:** Τιμές κάτω από `100 cm` εμφανίζονται ως ακέραιος αριθμός σε `cm` (π.χ. `52 cm`, `74 cm`), ενώ από `100 cm` και άνω σε μέτρα με 2 δεκαδικά (π.χ. `1,00 m`, `1,05 m`), μαζί με τις μεταβολές.
- **Επικύρωση & προειδοποίηση αλμάτων:** Απορρίπτονται μηδενικές, αρνητικές, NaN και εξωπραγματικές τιμές εκτός `30 – 150 cm`, ενώ εμφανίζεται μη-μπλοκαριστική προειδοποίηση για ακραία άλματα σε σχέση με την προηγούμενη μέτρηση.
- **Συνόψεις, εξαγωγές & γράφημα ύψους:** Το ύψος και οι μεταβολές του ενσωματώθηκαν στις συνόψεις ημέρας, μήνα και επιλεγμένων ημερών (UI, κείμενο, chat, PNG & `.xlsx`/`.csv`), καθώς και στο νέο adaptive γράφημα ύψους με δυναμικούς άξονες `cm`/`m`.

## [1.1.6] - 2026-12-26

- **Υποχρεωτική ημερομηνία γέννησης:** Απαιτείται ημερομηνία γέννησης στο onboarding και στο προφίλ, με καθαρή προτροπή συμπλήρωσης κατά την αναβάθμιση χωρίς καμία απώλεια ιστορικού.
- **Ηλικία σε ημέρες στο ημερολόγιο:** Εμφανίζεται διακριτικά η ηλικία σε ημέρες (`ημ. 1`, `ημ. 2`, ...) σε κάθε κελί από την Ημέρα γέννησης και μετά, με πλήρη adaptive κλιμάκωση.
- **Ηλικία σε όλες τις συνόψεις:** Ενσωμάτωση ηλικίας σε ημέρα, επιλεγμένη περίοδο και «Σύνοψη μήνα» (κάρτα «Ηλικία σήμερα» πρώτη αριστερά μόνο στον τρέχοντα μήνα, σε εβδομάδες έως 12 εβδ. και σε ημερολογιακούς μήνες έως 1 έτος).
- **Απαγόρευση μελλοντικών καταχωρήσεων:** Μπλοκάρισμα επιλογής και αποθήκευσης δεδομένων σε μελλοντική ημερομηνία ή μελλοντική ώρα εντός της σημερινής ημέρας.

## [1.1.5] - 2026-12-25

### Android 15 (SDK 35+) edge-to-edge & απομάκρυνση deprecated window APIs
- Προστέθηκε το [`EdgeToEdge.kt`](app/src/main/kotlin/com/dayone/app/ui/theme/EdgeToEdge.kt) με καθαρές σταθερές scrim, `SystemBarStyle.auto` factories συγχρονισμένα με την εναλλαγή φωτεινού/νυχτερινού θέματος, `Context.findComponentActivity()` και κοινά `WindowInsets` helpers (`dayOneHorizontalCutoutInsets`, `dayOneScaffoldWindowInsets`, `dayOneTopAppBarWindowInsets`).
- Ενημερώθηκε το [`MainActivity.kt`](app/src/main/kotlin/com/dayone/app/MainActivity.kt) με ρητό `enableEdgeToEdge(statusBarStyle, navigationBarStyle)` πριν το `setContent`, και αντικαταστάθηκε η άμεση πρόσβαση σε `Activity.window` / `WindowCompat.getInsetsController` στο [`Theme.kt`](app/src/main/kotlin/com/dayone/app/ui/theme/Theme.kt) με `DisposableEffect` + `enableEdgeToEdge(...)` ώστε να διατηρείται η αντίθεση των system bar icons χωρίς deprecated window APIs στον κώδικα εφαρμογής.
- Εφαρμόστηκαν συνεπή `displayCutout`, `safeDrawing` και `consumeWindowInsets` + `imePadding()` στα [`WelcomeScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/welcome/WelcomeScreen.kt), [`DayEntryScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/DayEntryScreen.kt), [`BabyProfileScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/profile/BabyProfileScreen.kt) (αφαίρεση διπλού padding σε status/nav bars), [`TimeSeriesScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/timeseries/TimeSeriesScreen.kt) και [`GoogleSheetsSyncScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/sheets/GoogleSheetsSyncScreen.kt) (αφαίρεση διπλού `navigationBarsPadding()`), καθώς και `weight(1f, fill = false)` στις προεπισκοπήσεις [`SummarySharePreviewDialog.kt`](app/src/main/kotlin/com/dayone/app/ui/components/SummarySharePreviewDialog.kt) και [`ChartSharePreviewDialog.kt`](app/src/main/kotlin/com/dayone/app/ui/timeseries/ChartSharePreviewDialog.kt) για landscape οθόνες.
- Προστέθηκαν τα [`EdgeToEdgeConfigTest.kt`](app/src/test/kotlin/com/dayone/app/EdgeToEdgeConfigTest.kt) και [`EdgeToEdgeInsetsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/EdgeToEdgeInsetsUiTest.kt), διατηρώντας απολύτως ανέπαφα τα drawables θηλασμού (`ic_feeding_*`), τα comic εικονίδια `v1.1.4` και την adaptive κλιμάκωση `v1.1.3`.

### Έκδοση
- Ορισμός έκδοσης **`1.1.5`** (`versionCode = 16`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.1.4] - 2026-12-25

### Νέο comic λογότυπο & εικονίδια βρεφικού προσώπου
- Αντικαταστάθηκε το [`assets/logo.png`](assets/logo.png) και το in-app [`logo.webp`](app/src/main/res/drawable-nodpi/logo.webp) με το νέο comic λογότυπο της **Μέρα Πρώτη**, και επαναδημιουργήθηκαν το [`dayone_sun_badge.png`](app/src/main/res/drawable-nodpi/dayone_sun_badge.png), το adaptive foreground [`ic_launcher_foreground.png`](app/src/main/res/drawable-nodpi/ic_launcher_foreground.png) (εντός ασφαλούς ζώνης χωρίς clipping) και όλα τα launcher icons (`mipmap-*`).
- Ενημερώθηκαν αυτόματα μέσω του `dayone_sun_badge.png` οι κεφαλίδες/avatars (`BabyAvatar`, onboarding, προφίλ) καθώς και οι κάρτες PNG συνόψεων (ημέρας, μήνα, επιλεγμένων ημερών) και γραφημάτων (`DaySummaryCardRenderer`, `ChartShareCardRenderer`).
- Αντικαταστάθηκε το γενικό `Icons.Rounded.ChildCare` με το νέο custom vector [`ComicBabyFaceIcon.kt`](app/src/main/kotlin/com/dayone/app/ui/components/ComicBabyFaceIcon.kt) στο [`CalendarScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarScreen.kt) και στο [`WelcomeScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/welcome/WelcomeScreen.kt), διατηρώντας απολύτως ανέπαφα τα drawables θηλασμού (`ic_feeding_*`) και την adaptive κλιμάκωση `v1.1.3`.

### Έκδοση
- Ορισμός έκδοσης **`1.1.4`** (`versionCode = 15`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.1.3] - 2026-12-23

### Adaptive κλιμάκωση ημερολογίου σε tablet & landscape
- Προστέθηκε το αυτοτελές [`CalendarAdaptiveMetrics.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarAdaptiveMetrics.kt) με ταξινόμηση viewport (`COMPACT_PORTRAIT`, `COMPACT_MEDIUM_LANDSCAPE`, `EXPANDED_TABLET_PORTRAIT`, `EXPANDED_TABLET_LANDSCAPE`), κλιμακωμένο `scaleFactor` (`1.0f..1.55f`) και ρητά όρια `min`/`max` για κοινή κλιμάκωση εικονιδίων, αριθμών, κελιών, legend και spacing (διατηρώντας ακριβή parity σε compact portrait `<= 412.dp`).
- Συνδέθηκαν τα adaptive metrics στα [`CalendarScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarScreen.kt) (`BoxWithConstraints` έξω από το `verticalScroll`, οριζόντια `displayCutout` insets σε `Scaffold`/`TopAppBar`/bottom bar), [`CalendarMonthGrid.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarMonthGrid.kt) (header, ύψος κελιών με clamped `fontScale`, legend & footer με διατήρηση όλων των `calendar_legend_*` test tags και scoped selectors) και [`CalendarDayGridCell.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarDayGridCell.kt) (διατήρηση `TextAutoSize` και `effectiveDayCircleSize` για υψηλό `fontScale`).

### Έλεγχοι & Έκδοση
- Προστέθηκαν unit tests στο [`CalendarAdaptiveMetricsTest.kt`](app/src/test/kotlin/com/dayone/app/CalendarAdaptiveMetricsTest.kt) και instrumented tests landscape / tablet portrait / tablet landscape στο [`CalendarCellMixedFeedingsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/CalendarCellMixedFeedingsUiTest.kt).
- Ορισμός έκδοσης **`1.1.3`** (`versionCode = 14`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.1.2] - 2026-12-23

### Διορθώσεις instrumented tests & calendar layout (`8e5a0e6`)
- Auto-size τυπογραφία (`FeedingsPrimaryAutoSize`, `FeedingsBreakdownAutoSize`), `10.dp` εικονίδια και συμπαγέστερη απόσταση (`1.5.dp`) στο [`CalendarDayGridCell.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarDayGridCell.kt) για αποφυγή overflow στα κελιά του μήνα.
- Σταθεροποίηση των `connectedDebugAndroidTest`: αποσαφήνιση των assertions του legend στο [`CalendarCellMixedFeedingsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/CalendarCellMixedFeedingsUiTest.kt) (`hasParent(hasTestTag(...))`), χρήση `ViewModelProvider` + `Dispatchers.Main.immediate` + `waitUntil` αποθήκευσης στο [`DayEntrySmokeTest.kt`](app/src/androidTest/kotlin/com/dayone/app/DayEntrySmokeTest.kt), και διόρθωση του path upload για τα XML αποτελέσματα (`app/build/outputs/androidTest-results/connected/`) στα [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) και [`.github/workflows/release.yml`](.github/workflows/release.yml).

### Τεκμηρίωση
- Συμπύκνωση του [`README.md`](README.md) σε καθαρή, σύντομη δομή (σκοπός, βασικές λειτουργίες, ιδιωτικότητα & προειδοποίηση μη κρυπτογραφημένου ZIP backup, διάθεση μέσω GitHub Releases / Google Play, βασικές εντολές build/test, επαληθευμένοι σύνδεσμοι εγγράφων/assets, άδεια Apache 2.0).

### Έκδοση & Υπογραφή
- Ορισμός έκδοσης **`1.1.2`** (`versionCode = 13`) στο [`app/build.gradle.kts`](app/build.gradle.kts) (διατηρώντας το tag `v1.1.1` ανέγγιχτο και το ασφαλές `signingConfigs.release` μέσω env vars / Gradle properties / `keystore.properties`) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.1.1] - 2026-12-23

### Vector εικονίδια θηλασμού (πάντα ορατή 2η γραμμή), brand χρώματα τίτλου, legend & CI gating
- Προστέθηκαν τα 3 vector drawables (`24dp` viewport, χωρίς `android:tint`, με explicit `fillColor`/`strokeColor`) στο `app/src/main/res/drawable/`: [`ic_feeding_breast.xml`](app/src/main/res/drawable/ic_feeding_breast.xml) (κεχριμπαρένια σταγόνα `#E79B33`), [`ic_feeding_supplement.xml`](app/src/main/res/drawable/ic_feeding_supplement.xml) (γαλάζιο μπιμπερό `#7FC8E8`) και [`ic_feeding_mixed.xml`](app/src/main/res/drawable/ic_feeding_mixed.xml) (μικτό — μισή σταγόνα + μισό μπιμπερό, κλειστό κενό).
- Αντικαταστάθηκε το παρενθετικό κείμενο στα κελιά ημερομηνιών μήνα (`CalendarDayGridCell.kt`) με compact `FlowRow` εικονιδίων + αριθμού (`11dp`, `tint = Color.Unspecified`, χωρίς παρενθέσεις), βασισμένο στο νέο `FeedingBreakdownItem` ([`DayModels.kt`](app/src/main/kotlin/com/dayone/app/domain/model/DayModels.kt)) και το `FeedingBreakdownFormatter.buildMonthCellBreakdownItems` ([`FeedingBreakdownFormatter.kt`](app/src/main/kotlin/com/dayone/app/domain/formatter/FeedingBreakdownFormatter.kt)). Παραλείπονται **μόνο** οι κατηγορίες με `0` και η 2η γραμμή εμφανίζεται **πάντα** όταν `total > 0` (ακόμα και με 1 μόνο μη-μηδενικό τύπο), διατηρώντας το πλήρες ελληνικό `contentDescription` χωρίς τον πλεονασμό «(με μητρικό γάλα)». Αυξήθηκε το ύψος κελιού στο [`CalendarMonthGrid.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarMonthGrid.kt) (`124f * fontScale`) ώστε το worst case `12+12+12` να μην κάνει clipping σε `320.dp` / `1.35x` `fontScale`.
- Ευθυγραμμίστηκαν τα χρώματα της επιγραφής **«Μέρα Πρώτη»** στην οθόνη του μήνα ([`CalendarScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarScreen.kt)) με τα exact χρώματα του λογοτύπου (`assets/logo.png`) μέσω των νέων tokens στο [`Color.kt`](app/src/main/kotlin/com/dayone/app/ui/theme/Color.kt) (`BrandLogoNavy` `#1E4063` / `BrandLogoGoldLight` `SunAmber` `#9C5E06` σε light theme, `BrandLogoNavyDark` `#9DC4E2` / `BrandLogoGold` `#F3AB45` σε dark theme — WCAG AA `>= 4.5:1`).
- Προστέθηκε μόνιμο legend (`FlowRow`) κάτω από το ημερολόγιο ([`CalendarMonthGrid.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarMonthGrid.kt)) με τις περιγραφές **Μητρικός**, **Συμπλήρωμα**, **Μικτός** δίπλα/κάτω από το **☀ Ημέρα γέννησης** (όταν υπάρχει στον μήνα), με ασφαλές wrap σε στενές οθόνες.
- Ενσωματώθηκε **CI gating** στο [`.github/workflows/release.yml`](.github/workflows/release.yml): νέο job `connected-tests` (unit tests, `compileDebugAndroidTestKotlin`, emulator `connectedDebugAndroidTest`) ως `needs:` πριν από το `release` job (ελάχιστα δικαιώματα `contents: read` top-level, `contents: write` μόνο στο `release`), και **`upload-artifact` με `if: always()`** για `app/build/reports/androidTests/connected/debug/` και `app/build/outputs/androidTest-results/connected/**/*.xml` τόσο στο [`release.yml`](.github/workflows/release.yml) όσο και στο [`build-apk.yml`](.github/workflows/build-apk.yml).
- Ενημερώθηκαν/επεκτάθηκαν τα unit & Compose UI tests στα [`FeedingBreakdownFormatterTest.kt`](app/src/test/kotlin/com/dayone/app/FeedingBreakdownFormatterTest.kt), [`CalendarDayOneTest.kt`](app/src/test/kotlin/com/dayone/app/CalendarDayOneTest.kt), [`ThemePaletteTest.kt`](app/src/test/kotlin/com/dayone/app/ThemePaletteTest.kt) και [`CalendarCellMixedFeedingsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/CalendarCellMixedFeedingsUiTest.kt) (1/2/3 τύποι, χωρίς παρενθέσεις, legend, χρώματα επιγραφής, `320.dp` / `1.35x` `fontScale` worst case `12+12+12`).

### Έκδοση & Υπογραφή
- Ορισμός έκδοσης **`1.1.1`** (`versionCode = 12`) στο [`app/build.gradle.kts`](app/build.gradle.kts), με διατήρηση του ασφαλούς `signingConfigs.release` (env vars / Gradle properties / `keystore.properties` fallback).

## [1.1.0] - 2026-12-23

### Ανάλυση θηλασμών σε 3 είδη, 2 συμπαγείς γραμμές στα κελιά μήνα & αφαίρεση «(με μητρικό γάλα)»
- Προστέθηκαν το κοινό model **`FeedingBreakdown`** (`breastOnly`, `formulaOnly`, `mixed`, `fromSlots`, `fromRecords`) στο [`DayModels.kt`](app/src/main/kotlin/com/dayone/app/domain/model/DayModels.kt) και ο single-source-of-truth formatter **`FeedingBreakdownFormatter`** στο [`FeedingBreakdownFormatter.kt`](app/src/main/kotlin/com/dayone/app/domain/formatter/FeedingBreakdownFormatter.kt), χωρίς αλλαγή του Room schema. Διαδόθηκε το `feedingBreakdown` σε `DayRecord`, `ResolvedDaySummary`, `SelectedDatesSummary`, [`BuildSelectedDatesSummaryUseCase.kt`](app/src/main/kotlin/com/dayone/app/domain/usecase/BuildSelectedDatesSummaryUseCase.kt), [`CalendarViewModel.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarViewModel.kt) και [`DayEntryViewModel.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/DayEntryViewModel.kt).
- Ενημερώθηκε το [`CalendarDayGridCell.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarDayGridCell.kt) με 2 συμπαγείς γραμμές θηλασμών (1η: `"{total} θηλ."` στα `11.sp`/`13.sp`/`FontWeight.Medium`, 2η: compact ανάλυση με ελληνικά `Μ`/`Σ`, λατινικό `Mix` και διαχωριστικό μέσης τελείας `·`, παραλείποντας τα μηδενικά — π.χ. **`"(2Μ · 2Σ · 4Mix)"`**, **`"(6Μ · 2Mix)"`**, **`"(8Μ)"`**, στα `9.sp`/`11.sp`/`onSurfaceVariant`) μέσα σε `Column` με `heightIn(min = 56.dp)`, `PlatformTextStyle(includeFontPadding = false)`, `maxLines = 1`, `softWrap = false`, `TextOverflow.Ellipsis` και πλήρες προσβάσιμο ελληνικό `contentDescription`. Ενημερώθηκε επίσης το [`CalendarMonthGrid.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarMonthGrid.kt) (`fontScale.coerceIn(1f, 1.5f)`).
- Εφαρμόστηκε η πλήρης φυσική ελληνική διατύπωση 3 ειδών (παραλείποντας τα μηδενικά, με σωστό ενικό/πληθυντικό, π.χ. **`"Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)"`**, **`"Θηλασμοί: 10 (7 μητρικά, 3 μικτοί)"`**) σε όλες τις συνόψεις **Ημέρας**, **Μήνα** και **Επιλεγμένων ημερών** (πλήρες κείμενο/clipboard, compact chat και κάρτες PNG) μέσω [`SummaryShareFormatter.kt`](app/src/main/kotlin/com/dayone/app/domain/formatter/SummaryShareFormatter.kt) και [`DaySummaryCardRenderer.kt`](app/src/main/kotlin/com/dayone/app/ui/share/DaySummaryCardRenderer.kt), διατηρώντας τον δείκτη `ml/θηλ.` (βάσει του συνόλου) αμετάβλητο.
- Αφαιρέθηκε πλήρως ο πλεονασμός **«(με μητρικό γάλα)»** (καθώς και οι παραλλαγές `"(μητρικό)"` / `"με μητρικό γάλα"`) από όλες τις παραγόμενες συνόψεις κειμένου, clipboard, compact chat και PNG.
- Προστέθηκε το [`FeedingBreakdownFormatterTest.kt`](app/src/test/kotlin/com/dayone/app/FeedingBreakdownFormatterTest.kt) και ενημερώθηκαν τα [`CalendarDayOneTest.kt`](app/src/test/kotlin/com/dayone/app/CalendarDayOneTest.kt), [`DerivedBreastMilkTest.kt`](app/src/test/kotlin/com/dayone/app/DerivedBreastMilkTest.kt), [`SummaryShareFormatterTest.kt`](app/src/test/kotlin/com/dayone/app/SummaryShareFormatterTest.kt), [`SelectedDatesSummaryTest.kt`](app/src/test/kotlin/com/dayone/app/SelectedDatesSummaryTest.kt), [`DaySummaryShareTest.kt`](app/src/test/kotlin/com/dayone/app/DaySummaryShareTest.kt) και [`CalendarCellMixedFeedingsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/CalendarCellMixedFeedingsUiTest.kt).

### Έκδοση, Υπογραφή & Τεκμηρίωση
- Ορισμός έκδοσης **`1.1.0`** (`versionCode = 11`) στο [`app/build.gradle.kts`](app/build.gradle.kts) με configuration-cache-safe fallback ανάγνωσης signing values από `keystore.properties` (χωρίς hardcoded μυστικά, env vars / Gradle properties παραμένουν κύρια πηγή για το CI).
- Ενημέρωση των [`README.md`](README.md) και [`SECURITY.md`](SECURITY.md) και επιβεβαίωση συνέπειας του [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) και του [`.github/workflows/release.yml`](.github/workflows/release.yml).

## [1.0.9] - 2026-12-23

### Πλήθος μικτών θηλασμών στις συνόψεις (κείμενο & PNG)
- Προστέθηκε κοινός helper υπολογισμού **`countMixedFeedingsInSlots`** στο [`DayModels.kt`](app/src/main/kotlin/com/dayone/app/domain/model/DayModels.kt) (επαναχρησιμοποιώντας τον ίδιο κανόνα με την οθόνη του μήνα για `FeedingType.MIXED`, χωρίς αλλαγή Room schema) και διαδόθηκε το πλήθος μικτών θηλασμών σε `DayEntryUiState`, `CalendarUiState`, `SelectedDatesSummary` και [`BuildSelectedDatesSummaryUseCase.kt`](app/src/main/kotlin/com/dayone/app/domain/usecase/BuildSelectedDatesSummaryUseCase.kt).
- Προστέθηκαν οι single-source-of-truth helpers **`SummaryShareFormatter.formatMixedFeedingsClause`** και **`SummaryShareFormatter.formatFeedingsSummaryLine`** στο [`SummaryShareFormatter.kt`](app/src/main/kotlin/com/dayone/app/domain/formatter/SummaryShareFormatter.kt) και εφαρμόστηκαν σε όλες τις συνόψεις **Ημέρας**, **Μήνα** και **Επιλεγμένων ημερών** (πλήρες κείμενο/clipboard, compact chat share και κάρτες PNG):
  - `mixedCount == 0` → `Θηλασμοί: {total}`
  - `mixedCount == 1` → `Θηλασμοί: {total} εκ των οποίων ο 1 ήταν μικτός`
  - `mixedCount >= 2` → `Θηλασμοί: {total} εκ των οποίων οι {mixedCount} ήταν μικτοί`
- Ενημερώθηκε το [`DaySummaryCardRenderer.kt`](app/src/main/kotlin/com/dayone/app/ui/share/DaySummaryCardRenderer.kt) ώστε να χρησιμοποιεί τον κοινό `formatMixedFeedingsClause` (`buildFeedingsCardSubtitle`), να αναδιπλώνει τους υπότιτλους με `StaticLayout` (`22f`) και να υπολογίζει δυναμικά το ύψος των tiles (`computeMetricTileHeight`) ώστε να μην αποκόπτονται ή υπερχειλίζουν οι πολυγραμμικοί υπότιτλοι.
- Προστέθηκαν/ενημερώθηκαν unit tests στα [`SummaryShareFormatterTest.kt`](app/src/test/kotlin/com/dayone/app/SummaryShareFormatterTest.kt), [`SelectedDatesSummaryTest.kt`](app/src/test/kotlin/com/dayone/app/SelectedDatesSummaryTest.kt) και [`DaySummaryShareTest.kt`](app/src/test/kotlin/com/dayone/app/DaySummaryShareTest.kt) για περιπτώσεις `0`, `1` και `>1` (π.χ. `10` συνολικά / `5` μικτοί) και δυναμικό ύψος PNG.

### Έκδοση & Τεκμηρίωση
- Ορισμός έκδοσης **`1.0.9`** (`versionCode = 10`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση των [`README.md`](README.md) και [`SECURITY.md`](SECURITY.md).

## [1.0.8] - 2026-12-22

### Πλήθος μικτών θηλασμών στην οθόνη του μήνα
- Προστέθηκε ο υπολογισμός **`mixedFeedingCount`** στα [`DayModels.kt`](app/src/main/kotlin/com/dayone/app/domain/model/DayModels.kt) (`DayRecord.mixedFeedingCount` και `ResolvedDaySummary.mixedFeedingCount`) και η διάδοσή του στο [`CalendarViewModel.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarViewModel.kt), εξ ολοκλήρου στη μνήμη από τα υφιστάμενα `feedingSlots` **χωρίς αλλαγή του Room schema ή migration**.
- Στο [`CalendarDayGridCell.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarDayGridCell.kt) εμφανίζεται κάτω από το πλήθος θηλασμών (`N θηλ.`) το πλήθος των μικτών θηλασμών με τη μορφή **`"N μικτ."`** (μόνο όταν `> 0`), με `styleLeadingMetric` (`SemiBold` tabular numerals + `Normal` label) και χρώμα `MaterialTheme.dayOneColors.feedings` (WCAG AA contrast σε light & dark theme), ακολουθώντας τη σύμβαση συντομογραφίας του κελιού και παραμένοντας γραμματικά αναλλοίωτο για ενικό και πληθυντικό (`"1 μικτ."`, `"10 μικτ."`).
- Κλειδώθηκε αυστηρά η μονή γραμμή στο `CalendarMetricLine` (`maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`, `TextAutoSize`), αυξήθηκε η κατακόρυφη χωρητικότητα κελιού στο [`CalendarMonthGrid.kt`](app/src/main/kotlin/com/dayone/app/ui/calendar/CalendarMonthGrid.kt) (`110f * fontScale.coerceIn(1f, 1.35f)`) με συμπαγή padding για `>= 5` δείκτες, και προστέθηκαν Compose `@Preview`s για κανονικό κελί, στενό κελί με διψήφιο `"10 μικτ."` και στενό κελί με `fontScale = 1.35f`.
- Ενημερώθηκαν τα unit tests στο [`CalendarDayOneTest.kt`](app/src/test/kotlin/com/dayone/app/CalendarDayOneTest.kt) (συμπεριλαμβανομένου cell-cache invalidation σε αλλαγή `SUPPLEMENT` → `MIXED` και `0`/`1`/`10` μικτών) και προστέθηκε το [`CalendarCellMixedFeedingsUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/CalendarCellMixedFeedingsUiTest.kt) (με `v2.createComposeRule`) που ελέγχει τη σειρά εμφάνισης, την απόκρυψη σε `0`, τη μονή γραμμή (`lineCount == 1`) και την απουσία visual overflow σε `320.dp` με `fontScale = 1.0f` και `1.35f`.

### Συνέχεια πλατφόρμας, tooling & προηγούμενων διορθώσεων
- Διατηρούνται πλήρως το **`compileSdk = 37.1`** (`release(37) { minorApiLevel = 1 }`, `targetSdk = 36`) και το **`compose-bom:2026.12.00`**, το core tooling bump (**Gradle `9.9.4`**, **AGP `9.5.3`**, **Kotlin `2.5.0`**, **KSP `2.3.15`**, **Room `2.8.5`**, **WorkManager `2.12.0`**, **DocumentFile `1.1.0`**), το state-based **`TextFieldState`** στο `FeedingSlotDialog`, το **`v2.createComposeRule`** στα instrumented tests και τα **0 compiler warnings**.
- Διατηρούνται πλήρως οι διορθώσεις των προηγούμενων εκδόσεων (`v1.0.6` / `v1.0.7`), συμπεριλαμβανομένου του deduplicated αυτόματου SAF/WorkManager backup `.zip`, της ακριβούς στρογγυλοποίησης `g` → `kg` και της 100% offline-first και plaintext-first (χωρίς κρυπτογράφηση) αρχιτεκτονικής.

### Έκδοση & Τεκμηρίωση
- Ορισμός έκδοσης **`1.0.8`** (`versionCode = 9`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.0.7] - 2026-12-21

### Αναβάθμιση Core Tooling, `compileSdk 37.1` & Compose BOM `2026.12.00`
- Αναβαθμίστηκαν τα core tooling & βιβλιοθήκες στο [`gradle/libs.versions.toml`](gradle/libs.versions.toml) και [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties): **Gradle `9.9.4`**, **AGP `9.5.3`**, **Kotlin `2.5.0`**, **KSP `2.3.15`**, **Room `2.8.5`**, **WorkManager `2.12.0`** και **DocumentFile `1.1.0`** (PR #8).
- Αναβαθμίστηκε το `compileSdk` σε **`37.1`** (`release(37) { minorApiLevel = 1 }`, διατηρώντας `targetSdk = 36`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενεργοποιήθηκε το **`compose-bom:2026.12.00`** (με transitive `androidx.core:1.19.0`), με αυτόματη εγκατάσταση της πλατφόρμας `platforms;android-37.1` στα CI/Release workflows ([`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml), [`.github/workflows/release.yml`](.github/workflows/release.yml)) και ενημερωμένες οδηγίες στο [`README.md`](README.md) (PR #10).

### Καθαρισμός Kotlin `2.5.0` & Compose `1.13.1` Warnings
- Μετατράπηκε το `BasicTextField` των ωρών/λεπτών στο [`FeedingSlotDialog.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/FeedingSlotDialog.kt) στο state-based `BasicTextField(state: TextFieldState, ...)` με `InputTransformation.byValue` (διατηρώντας ακριβώς την ίδια συμπεριφορά εισαγωγής, validation και focus).
- Μεταφέρθηκαν τα Compose UI instrumented tests ([`DayEntrySmokeTest.kt`](app/src/androidTest/kotlin/com/dayone/app/DayEntrySmokeTest.kt), [`ProfileHistoryAndSummaryPreviewUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/ProfileHistoryAndSummaryPreviewUiTest.kt)) σε `androidx.compose.ui.test.junit4.v2.createComposeRule`, με διόρθωση των `UnrememberedMutableState` lint checks και ρητό έλεγχο των επιστρεφόμενων τιμών `GetTextLayoutResult`.
- Καθαρίστηκαν όλα τα Kotlin `2.5.0` `RETURN_VALUE_NOT_USED` / `RETURN_VALUE_NOT_USED_COERCION` warnings με ρητό χειρισμό (`fold` / `onFailure` / `addSuppressed` / `setFeatureIfSupported` / `for` loops), επιτυγχάνοντας **0 compiler warnings** σε `main`, `test` και `androidTest` (PR #11).

### Συνέχεια, Έκδοση & Τεκμηρίωση
- Διατηρούνται πλήρως όλες οι διορθώσεις της `v1.0.6` (συμπεριλαμβανομένου του deduplicated αυτόματου SAF/WorkManager backup `.zip`) καθώς και η 100% offline-first και plaintext-first (χωρίς κρυπτογράφηση) αρχιτεκτονική.
- Ορισμός έκδοσης **`1.0.7`** (`versionCode = 8`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση του [`SECURITY.md`](SECURITY.md).

## [1.0.6] - 2026-12-20

### Απλοποίηση «Πάνες» & διόρθωση «Καθαρισμός ζύγισης» στη Σημερινή καταγραφή
- Αφαιρέθηκαν τα ολογράφως δευτερεύοντα σχόλια κάτω από την **Ούρηση** και την **Κένωση** στο `DiapersSection` ([`DayEntryCareSections.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/DayEntryCareSections.kt)), ώστε να εμφανίζονται καθαρά μόνο οι τίτλοι **Ούρηση** / **Κένωση**, το checkbox και το stepper (`−` / αριθμός / `+`).
- Διατηρήθηκε πλήρης προσβασιμότητα και testability μέσω `stateDescription` (`diaperCountStateDescription`: *«Έγινε αλλαγή (N)»* / *«Καμία καταχώρηση»*) και `contentDescription` (*«Πλήθος Ούρηση: N»* / *«Πλήθος Κένωση: N»*) στο merged toggleable row και στο counter, με διατήρηση του ελάχιστου ύψους touch target `48.dp`.
- Διορθώθηκε το clipping/truncation του κουμπιού **«Καθαρισμός ζύγισης»** στην κάρτα **«Βάρος νεογνού»** ([`WeightSection.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/WeightSection.kt)) με καθαρό κείμενο, `maxLines = 2`, `softWrap = true`, `TextOverflow.Ellipsis` και `PaddingValues(horizontal = 12.dp, vertical = 8.dp)` χωρίς visual overflow σε στενές οθόνες και αυξημένο `fontScale`.

### Ακριβής στρογγυλοποίηση `g` → `kg`
- Αντικαταστάθηκε η διαίρεση κινητής υποδιαστολής (`grams / 1000f`) με ακριβή δεκαδική στρογγυλοποίηση `BigDecimal` (`RoundingMode.HALF_UP`, 2 δεκαδικά) στα `formatWeightKg`, `formatWeightKgCompact` και `formatWeightGramsAndKg` ([`GreekFormattingCore.kt`](app/src/main/kotlin/com/dayone/app/domain/formatter/GreekFormattingCore.kt), [`GreekFormatters.kt`](app/src/main/kotlin/com/dayone/app/ui/util/GreekFormatters.kt)) και στο live preview της `DayEntryUiState` (`previewWeightKgLabel`, [`DayEntryViewModel.kt`](app/src/main/kotlin/com/dayone/app/ui/dayentry/DayEntryViewModel.kt)), ώστε το `3675 g` να αποδίδεται σωστά ως `3,68 kg` (όχι `3,67 kg`).

### Αποφυγή διπλών ZIP στο αυτόματο backup (SAF / WorkManager)
- Ορίστηκε ρητό μη μηδενικό `initialDelay` στον περιοδικό `WorkManagerBackupScheduler` (`computePeriodicAutoBackupSpec`, [`WorkManagerBackupScheduler.kt`](app/src/main/kotlin/com/dayone/app/data/backup/WorkManagerBackupScheduler.kt)) ώστε η ενεργοποίηση αυτόματου backup να μην εκκινεί αμέσως worker που συγκρούεται με το **«Backup τώρα»**, και προστέθηκε `ensureScheduled` με `ExistingPeriodicWorkPolicy.KEEP` για την εκκίνηση της εφαρμογής ([`BackupScheduler.kt`](app/src/main/kotlin/com/dayone/app/domain/backup/BackupScheduler.kt), [`DayOneApplication.kt`](app/src/main/kotlin/com/dayone/app/DayOneApplication.kt)).
- Προστέθηκε single-flight deduplication στον [`AutoBackupExecutor.kt`](app/src/main/kotlin/com/dayone/app/data/backup/AutoBackupExecutor.kt) (συγχώνευση επικαλυπτόμενων `runBackup` αιτημάτων με ασφαλή χειρισμό `CancellationException` και ανανέωση forced αιτήματος όταν ο worker κάνει `Skipped`) και PII-free logs στον [`AutoBackupWorker.kt`](app/src/main/kotlin/com/dayone/app/data/backup/AutoBackupWorker.kt) / [`AppContainer.kt`](app/src/main/kotlin/com/dayone/app/di/AppContainer.kt).
- Σκληρύνθηκε το [`GoogleSheetsSyncViewModel.kt`](app/src/main/kotlin/com/dayone/app/ui/sheets/GoogleSheetsSyncViewModel.kt) με ατομικό `tryStartWork()` (`compareAndSet`), `finally` reset του `isWorking` και επαναπρογραμματισμό του περιοδικού backup μετά από επιτυχημένο άμεσο ή χειροκίνητο πλήρες `.zip`.
- Διορθώθηκε το fallback καθαρισμού στο `DocumentFileDirectoryOps.renameTo` ([`SafBackupStorage.kt`](app/src/main/kotlin/com/dayone/app/data/backup/SafBackupStorage.kt)) ώστε όταν ο πάροχος SAF αλλάζει URI/id χωρίς να επιστρέφει όνομα, να διαγράφεται σωστά το παλιό/renamed αρχείο αντί να μένουν δύο ZIP.
- Προστέθηκαν unit tests στο [`AutoBackupDeduplicationTest.kt`](app/src/test/kotlin/com/dayone/app/AutoBackupDeduplicationTest.kt).

### Tests, Τεκμηρίωση & Έκδοση
- Προστέθηκαν unit tests ([`WeightKgFormattingAndDiaperSemanticsTest.kt`](app/src/test/kotlin/com/dayone/app/WeightKgFormattingAndDiaperSemanticsTest.kt)) για τη στρογγυλοποίηση `g` → `kg`, τα non-finite όρια, το `previewWeightKgLabel` και το `diaperCountStateDescription`.
- Προστέθηκαν Compose/instrumented tests στο [`DayEntrySmokeTest.kt`](app/src/androidTest/kotlin/com/dayone/app/DayEntrySmokeTest.kt) για τις απλοποιημένες γραμμές Πάνες με semantics, την απόδοση `3675 g` → `3,68 kg` και την απουσία visual overflow στο κουμπί **«Καθαρισμός ζύγισης»** (`320.dp`, `fontScale = 1.35f`).
- Ορισμός έκδοσης **`1.0.6`** (`versionCode = 7`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση των [`SECURITY.md`](SECURITY.md) και `docs/` (`qa-checklist.md`, `release.md`), με διατήρηση της offline-first και plaintext-first (χωρίς κρυπτογράφηση) φύσης.

## [1.0.5] - 2026-12-20

### Διόρθωση layout & truncation κάρτας «Διαχείριση δεδομένων & ιστορικού» στο Προφίλ
- Περιορίστηκε ο τίτλος **«Εξαγωγή & Ενημέρωση ιστορικού»** στο `HistoryDataManagementSection` ([`BabyProfileSections.kt`](app/src/main/kotlin/com/dayone/app/ui/profile/BabyProfileSections.kt)) σε έως **2 συμπαγείς γραμμές** (`titleMedium` στα `15.sp` / `lineHeight = 20.sp`, `maxLines = 2`, `TextOverflow.Ellipsis`), ώστε να μη σπάει σε 3 ψηλές γραμμές.
- Συμπτύχθηκε το subtitle (*«Αντίγραφα, επαναφορά & διαγραφή»*, `bodySmall` με `lineHeight = 18.sp`, `maxLines = 2`, `softWrap = true`, `TextOverflow.Ellipsis` ως δίχτυ ασφαλείας) ώστε να αποδίδεται καθαρά χωρίς `visualOverflow` σε στενές οθόνες και μεγαλύτερο `fontScale`, διατηρώντας πλήρως την offline-first και plaintext-first (χωρίς κρυπτογράφηση) συμπεριφορά.
- Βελτιστοποιήθηκαν τα εσωτερικά paddings (`14.dp`) και spacing (`12.dp`) του `Row(Alignment.CenterVertically)` με σταθερό κυκλικό icon container `40.dp`, `Column(Modifier.weight(1f))` και trailing chevron `20.dp`, με επιβεβαίωση `lineCount` / `!hasVisualOverflow` στο [`ProfileHistoryAndSummaryPreviewUiTest.kt`](app/src/androidTest/kotlin/com/dayone/app/ProfileHistoryAndSummaryPreviewUiTest.kt).

### Τεκμηρίωση & Έκδοση
- Ορισμός έκδοσης **`1.0.5`** (`versionCode = 6`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση των [`SECURITY.md`](SECURITY.md) και `docs/` (`qa-checklist.md`, `release.md`).

## [1.0.4] - 2026-12-20

### Βελτίωση ενότητας «Διαχείριση δεδομένων & ιστορικού» στο Προφίλ
- Βελτιώθηκε η τυπογραφία και η διάταξη της κάρτας **«Εξαγωγή & Ενημέρωση ιστορικού»** στο `HistoryDataManagementSection` ([`BabyProfileSections.kt`](app/src/main/kotlin/com/dayone/app/ui/profile/BabyProfileSections.kt)): αντικατάσταση του μονόγραμμου auto-size κειμένου με καθαρή ιεραρχία `titleMedium` / `bodyMedium`, κατάλληλο `maxLines` / `TextOverflow.Ellipsis` και `Modifier.weight(1f)` ώστε να μην κόβεται ο τίτλος με αποσιωπητικά στη μέση της φράσης.
- Συντομεύτηκε και καθαρίστηκε το subtitle (*«Αντίγραφα .zip/.xlsx/.csv, επαναφορά & διαγραφή»*) με διατήρηση της offline-first, plaintext-first φύσης (χωρίς κρυπτογράφηση) και αποφυγή περιττού σπασίματος σε 3 γραμμές.
- Εναρμονίστηκε η κάρτα με τα υπόλοιπα cards της οθόνης Προφίλ (`RoundedCornerShape(18.dp)`, ενιαίο surface/border/padding, κυκλικό badge εικονιδίου `Icons.Rounded.FolderZip` με διακριτικό `secondaryContainer` tint, κεντραρισμένο leading icon / κείμενο / chevron) και προστέθηκε καθαρός διαχωρισμός (`HorizontalDivider` + vertical spacing) κάτω από το κουμπί αποθήκευσης (`✓`) στο [`BabyProfileScreen.kt`](app/src/main/kotlin/com/dayone/app/ui/profile/BabyProfileScreen.kt).

### Τεκμηρίωση & Έκδοση
- Ορισμός έκδοσης **`1.0.4`** (`versionCode = 5`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση των [`SECURITY.md`](SECURITY.md) και `docs/` (`qa-checklist.md`, `release.md`).

## [1.0.3] - 2026-12-20

### Μεταφορά «Εξαγωγή & Ενημέρωση ιστορικού» στο Προφίλ
- Αφαιρέθηκε η κάρτα/ενέργεια **«Εξαγωγή & Ενημέρωση ιστορικού»** (`GoogleSheetsSyncEntryCard`) από το **Ημερολόγιο του Μήνα** (`CalendarScreen`), διατηρώντας μόνο το in-app banner υπενθύμισης backup όπου είναι ενεργό και καθαρίζοντας τα περιττά imports.
- Ενσωματώθηκε στην οθόνη **Προφίλ** (`BabyProfileScreen`, ενότητα **«Διαχείριση δεδομένων & ιστορικού»** στο `BabyProfileSections.kt`), μόνο εκτός onboarding, με πλήρη διατήρηση των κανόνων offline-first, plaintext-first backup (`.zip`, `.xlsx`, `.csv`), SAF/CSV validation και ελληνικών labels.
- Προστέθηκε `refreshIfPersistedProfileChanged()` στο `BabyProfileViewModel` ώστε μετά από επαναφορά `.zip` μέσω του Προφίλ να ανανεώνονται αυτόματα τα αποθηκευμένα στοιχεία προφίλ χωρίς να χάνονται τυχόν μη αποθηκευμένες αλλαγές όταν η βάση δεν άλλαξε.

### Exact Image Preview για Summary PNG
- Προστέθηκε διάλογος προεπισκόπησης και επιβεβαίωσης **`SummarySharePreviewDialog`** (με το ίδιο UX μοτίβο με το `ChartSharePreviewDialog`) πριν ανοίξει το Android share sheet για τις κάρτες **Σύνοψης Ημέρας**, **Σύνοψης Μήνα** και **Σύνοψης Επιλεγμένων Ημερών**.
- Προστέθηκαν τα `RenderedSummarySharePreview`, `renderSummarySharePreview` (cancellation-safe, χωρίς εγγραφή στο δίσκο) και `writeSummaryPngBytes` στο `DaySummaryShareManager`, ώστε η προεπισκόπηση και το τελικό `.png` να είναι byte-for-byte ίδια.
- Διατηρήθηκαν τα chips ιδιωτικότητας **«Όνομα»** και **«Σημειώσεις»** (`SummaryPrivacyFilterChips`) με ζωντανή ανανέωση της προεπισκόπησης, τα μοναδικά ονόματα αρχείων, ο ξεχωριστός καθαρισμός `summary_*` / `chart_*` PNGs και η εγγύηση ότι σε ακύρωση δεν μένουν ορφανά προσωρινά αρχεία.

### Tests, Τεκμηρίωση & Έκδοση
- Προστέθηκαν unit, Compose UI (`ProfileHistoryAndSummaryPreviewUiTest`) και instrumented (`BackupResetAndShareInstrumentedTest`) έλεγχοι για τη μεταφορά της ενέργειας στο Προφίλ, το reload προφίλ μετά από restore και το summary PNG preview/confirmation (συμπεριλαμβανομένου του καθαρισμού σε ακύρωση).
- Ορισμός έκδοσης **`1.0.3`** (`versionCode = 4`) στο [`app/build.gradle.kts`](app/build.gradle.kts) και ενημέρωση των [`SECURITY.md`](SECURITY.md), [`README.md`](README.md) και `docs/` (`qa-checklist.md`, `MIGRATION_AND_RELEASE.md`, `release.md`).

## [1.0.2] - 2026-12-20

### Release CI & Checksums
- **Αυτόματο `SHA256SUMS.txt` στο [`.github/workflows/release.yml`](.github/workflows/release.yml)**: αμέσως μετά το `apksigner verify`, δημιουργείται το `SHA256SUMS.txt` μέσα στον φάκελο `app/build/outputs/apk/release` (με σκέτο όνομα αρχείου `app-release.apk`), επαληθεύεται με `sha256sum -c SHA256SUMS.txt`, εκτυπώνεται στα logs και ανεβαίνει μαζί με το `app-release.apk` τόσο ως workflow artifact (`meraproti-release-apk`) όσο και ως asset στο GitHub Release (χωρίς `--clobber`).

### Restore Rollback, Cancellation & Executor (P1 Hardening)
- **Ακριβές rollback DataStore & post-commit hook**: προστέθηκε `restoreExactSettings(snapshot)` στα `BackupSettingsStore` / `DataStoreBackupSettingsStore` και αποθήκευση snapshot των προηγούμενων DataStore ρυθμίσεων πριν από κάθε επαναφορά. Σε αποτυχία ή ακύρωση μετά το DataStore edit (συμπεριλαμβανομένου του `backupScheduler.syncSchedule(...)` μέσω `onAfterSettingsCommitted`), εκτελείται rollback σε `NonCancellable` (DataStore + Room + διαγραφή staged φωτογραφίας μόνο εφόσον πέτυχε το DB rollback).
- **Πολιτική `metadata.profile == null` & `isOnboardingCompleted`**: διατηρείται η τιμή `isOnboardingCompleted` από το backup αντί να εξαναγκάζεται σε `true`. Όταν `metadata.profile == null` με ενεργοποιημένη επαναφορά μεταδεδομένων, το `REPLACE_ALL` διαγράφει το τοπικό προφίλ και καθαρίζει την παλιά φωτογραφία μόνο μετά από επιτυχή δέσμευση DB/DataStore/hook, ενώ το `MERGE_UPSERT` διατηρεί το τοπικό προφίλ και τη φωτογραφία ανέπαφα (αντίστοιχη περιγραφή στο `ImportPreviewCard`).
- **Ασφαλής διάδοση `CancellationException` & `AutoBackupExecutor`**: προστέθηκαν helpers `runCatchingExceptCancellation` / `rethrowIfCancellation()` ώστε να μην καταπίνεται η ακύρωση coroutine σε import, backup, restore, SAF, file manager, photo store και reset. Το `AutoBackupExecutor` ευθυγραμμίστηκε με το συμβόλαιο DataStore (`getSettings`, `recordBackupSuccess`, `setLastAutoBackupError` via `recordErrorBestEffort`) ώστε μη-cancellation σφάλματα I/O να επιστρέφουν `AutoBackupRunResult.Error` αντί να ρίχνουν exception.

### CSV Round-Trip & Αυστηρότερη Επικύρωση JSON / UTF-8
- **Lossless CSV apostrophe round-trip**: ενημερώθηκαν τα `neutralizeFormula` / `deneutralizeFormula` (`GoogleSheetsCsvCodec`) ώστε να διατηρούν ακριβώς σημειώσεις που ξεκινούν ήδη με έναν ή περισσότερους αποστρόφους πριν από formula trigger (`=foo` ↔ `'=foo` ↔ `''=foo`, `'+`, `'-`, `'@`, `'\t`, `' =`), αφήνοντας αμετάβλητα τα `'`, `''` και `'αριστερό`.
- **Αυστηρό `BackupJsonCodec` & UTF-8**: allowlist πεδίων schema v1 (απόρριψη unknown keys σε root, `profile` και `settings`), εύρος έτους γέννησης `2000..(τρέχον έτος + 1)` με παραμετροποιήσιμο `referenceYear`, απόρριψη raw unescaped control characters (`< 0x20`) και ασύζευκτων UTF-16 surrogates (αποδεχόμενο έγκυρα ζεύγη), και αυστηρή αποκωδικοποίηση UTF-8 (`CodingErrorAction.REPORT`) για το `profile_settings.json` στο `BackupZipCodec`.

### Snapshot Consistency, Non-Destructive Writes & SAF / Reset
- **Μείωση κινδύνου μικτού backup & upfront size checks**: transactional ανάγνωση `readBackupDatabaseSnapshot()` με έως 2 προσπάθειες αν αλλάξει το `lastDataChangeEpochMs` ενδιάμεσα, έλεγχος `getPhotoSizeBytes` πριν τη φόρτωση φωτογραφίας στη μνήμη, έλεγχος ασυμπίεστου μεγέθους πριν το `BackupZipCodec.encode`, streaming `BoundedOutputStream` και έλεγχος `OpenableColumns.SIZE` πριν την ανάγνωση στο `readImportBytes`.
- **Μη καταστροφικές εγγραφές (`NonDestructiveFileWriter`)**: μοναδικά ονόματα τοπικών αρχείων (`_2`, `_3`, …) με εγγραφή σε `.tmp` και επαλήθευση μεγέθους πριν το rename, καθώς και άρνηση εγγραφής σε μη κενό SAF προορισμό στο `writeZipToUri` (χωρίς να ανοιχτεί output stream).
- **Επαλήθευση SAF & retry διαγραφής στο reset**: έλεγχος τελικού ονόματος (`isExpectedCommittedAutoBackupName`) μετά το rename/create και στη λίστα φακέλου, αναφορά αποτυχίας καθαρισμού temp/stale `.tmp` αρχείων στο `rotationWarning`, έλεγχος `.tmp` που απομένουν στο `deleteAutoBackupFiles`, και διατήρηση της άδειας `treeUri` σε αποτυχία εξωτερικής διαγραφής κατά το reset με επιλογή **«Επανάληψη διαγραφής»** πριν τη «Συνέχεια» (αποδέσμευση permission στο acknowledge ή στο `onCleared()`).

### Τεκμηρίωση & Έκδοση
- Ορισμός έκδοσης **`1.0.2`** (`versionCode = 3`) στο [`app/build.gradle.kts`](app/build.gradle.kts).
- Ευθυγράμμιση των [`SECURITY.md`](SECURITY.md), [`README.md`](README.md) και `docs/` (`release.md`, `MIGRATION_AND_RELEASE.md`, `qa-checklist.md`) με το αυτόματο `SHA256SUMS.txt`, τις P1 βελτιώσεις και το εύρος διανομής APK.

## [1.0.1] - 2026-12-20

### Sharing Privacy & Μοναδικά PNG
- **Προαιρετική ανωνυμοποίηση/εξαίρεση**: chips **«Όνομα»** και **«Σημειώσεις»** στον διάλογο κοινοποίησης (εφαρμόζονται σε προεπισκόπηση, αντιγραφή, compact κείμενο και κάρτες PNG για Ημέρα, Μήνα και Επιλεγμένες ημέρες).
- **Μοναδικά ονόματα PNG & ξεχωριστός καθαρισμός**: UTC `timestamp` + `nonce` σε `summary_*` και `chart_*` PNGs ώστε γρήγορες διαδοχικές κοινοποιήσεις να μη διαγράφουν unread αρχεία, ξεχωριστή διατήρηση ανά κατηγορία (`60s` unread grace period, έως `5`/κατηγορία, hard cap `20`, `maxAge 24h`) και `cleanAllSharePngs` στο full reset.
- **Προεπισκόπηση & επιβεβαίωση για chart PNG**: νέο `ChartSharePreviewDialog` που προβάλλει την ίδια ακριβώς εικόνα/bytes με το τελικό PNG (χωρίς όνομα ή σημειώσεις) και δυναμικό left gutter για αποφυγή περικοπής μεγάλων Y-axis labels.
- **Clipboard & `FileProvider` grants**: ενιαίο helper `buildSensitiveClipData` (`EXTRA_IS_SENSITIVE` σε API 33+ / compat extra σε API < 33), διάδοση `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` στους share choosers (`DaySummaryShareManager` & `GoogleSheetsFileManager`) και `ClipData.newUri(...)` για spreadsheet exports.
- **Instrumented tests**: ενημέρωση/προσθήκη tests στο [`BackupResetAndShareInstrumentedTest.kt`](app/src/androidTest/kotlin/com/dayone/app/BackupResetAndShareInstrumentedTest.kt) για πραγματικό read-only `FileProvider` URI grant/revoke (Summary PNG, Chart PNG και CSV) σε εξωτερικό UID, `EXTRA_IS_SENSITIVE` στο `ClipboardManager` και απόρριψη μη-JPEG bytes.

### Αυστηρότερο Validation & Import
- **Backup `.zip`**: αυστηρό allowlist (`history.xlsx`, `profile_settings.json`, `baby_photo.jpg`), απόρριψη unknown, duplicate (και case-insensitive) και directory entries, όριο `256 KB` για `profile_settings.json`, απόρριψη null bytes και έλεγχος JPEG magic bytes (`FF D8 FF`) πριν από το decode.
- **`BackupJsonCodec` & ασφαλές decode**: όριο βάθους JSON (`32`), όριο μεγέθους `256 KB`, απόρριψη διπλότυπων JSON keys, αυστηρός ακέραιος έλεγχος `backupSchemaVersion` (απόρριψη π.χ. `1.9` / `1.0` / `"1"`), αυστηρός έλεγχος τύπων/τιμών σε `exportedAtEpochMs`, `profile` (`name`, `gender`, `birthDate` `1900–2100`, flags) και `settings`, καθώς και pre-flight validation + ασφαλές decode στο `AndroidBabyPhotoStore` (`10 MB`, `16.384 px`, `64 MP`, MIME check, EXIF orientation).
- **Όρια πεδίων**: μείωση ελάχιστου βάρους από `500 g` σε `250 g` για εξαιρετικά πρόωρα νεογνά, όριο ονόματος (`<= 80`, χωρίς control chars), σημείωσης (`<= 500`) και διαστημάτων ανά ημέρα (`<= 48`), με μετρητές και inline error states στο UI.
- **CSV & XLSX**: `deneutralizeFormula` για καθαρό CSV round-trip σημειώσεων που ξεκινούν με `=`, `+`, `-`, `@` (διατηρώντας κανονικές σημειώσεις όπως `'αριστερό`), και απόρριψη διπλότυπων/μη ασφαλών `.xlsx` ZIP entries (όριο `128` entries).

### Docs Alignment, Release & Repo Hygiene
- Ευθυγράμμιση διατυπώσεων σε [`README.md`](README.md), [`CHANGELOG.md`](CHANGELOG.md) και `docs/` (`MIGRATION_AND_RELEASE.md`, `qa-checklist.md`, `release.md`) για την best-effort φύση του SAF rotation, τα όρια του reset και τους ελέγχους release verification.
- Προσθήκη [`SECURITY.md`](SECURITY.md) (πολιτική αναφοράς ευπαθειών, plaintext-first μοντέλο, `FileProvider`, actions pinning & προαιρετικό CodeQL) και [`.github/dependabot.yml`](.github/dependabot.yml) (εβδομαδιαία updates για Gradle & GitHub Actions).
- Ορισμός έκδοσης **`1.0.1`** (`versionCode = 2`) στο [`app/build.gradle.kts`](app/build.gradle.kts).

## [1.0.0] — 2026-12-20

### Ακεραιότητα Δεδομένων, Backup & Επαναφορά (P0)
- **Plaintext & SAF disclosures**: σαφής ενημέρωση στο UI και στα docs ότι τα `.zip` αντίγραφα είναι μη κρυπτογραφημένα (plaintext) και ότι φάκελος SAF που συγχρονίζεται σε cloud ενδέχεται να τα ανεβάσει εκτός συσκευής.
- **Μη καταστροφική, staged επαναφορά `.zip`**: pre-flight cross-validation (`history.xlsx`, `profile_settings.json`, `baby_photo.jpg`, `hasPhoto`), διόρθωση photo-preservation bug όταν `hasPhoto == false`, ρητό σφάλμα σε ελλιπή/κενή/μη αποκωδικοποιήσιμη φωτογραφία, ατομικές `@Transaction` δεσμεύσεις Room και rollback βάσης/staged φωτογραφίας σε αποτυχία DataStore.
- **Επιβεβαιωμένη καταγραφή & σειριοποίηση**: το `lastBackupEpochMs` ενημερώνεται μόνο μετά από επιβεβαιωμένη, επαληθευμένη εγγραφή πλήρους `.zip` (όχι σε `.xlsx`/`.csv`, όχι σε ακύρωση share/save sheet), το κουμπί υπενθύμισης οδηγεί σε `.zip`, και προστέθηκε κοινό `Mutex` μεταξύ manual backup, worker και reset.
- **Ασφαλές SAF auto-backup & WorkManager**: collision-free ονομασία (`meraproti_autobackup_YYYY-MM-DD_HHmmss_<suffix>.zip`), εγγραφή σε `.tmp` → επαλήθευση read-back → rename, αυστηρή rotation έως 5 αυτόματων backup (χωρίς διαγραφή χειροκίνητων/ξένων `.zip`), exponential backoff `Result.retry()` για παροδικά σφάλματα I/O και άμεσο μόνιμο σφάλμα σε ανάκληση άδειας SAF.
- **Ειλικρινές reset & DataStore hardening**: `releasePersistableUriPermission` σε αλλαγή φακέλου/reset, πλήρης καθαρισμός ρυθμίσεων/υπενθύμισης (ώστε να μην πετάει reminder σε άδεια εφαρμογή), καθαρισμός cache PNGs, προαιρετική διαγραφή εξωτερικών `meraproti_autobackup_*.zip` (προεπιλογή: διατήρηση), εξαίρεση `datastore/backup_settings.preferences_pb` από `backup_rules.xml` & `data_extraction_rules.xml`, και εμφανής προειδοποίηση σε corruption του DataStore.

### Κοινοποίηση Σύνοψης
- Ενιαίο dialog διπλής επιλογής (**Κείμενο** / **Εικόνα PNG**) σε **Σύνοψη Ημέρας**, **Σύνοψη Μήνα** και **Σύνοψη Επιλεγμένων Ημερών**.
- **Compact κείμενο** για Viber / Messenger (χωρίς `────`, χωρίς περιττό `EXTRA_SUBJECT`, με απόκρυψη ελλιπών/μηδενικών πεδίων).
- **Offline κάρτα PNG** (`1080 px`, ελληνική τυπογραφία, ημερομηνία/εύρος, σύμβολο ήλιου και διακριτικό λογότυπο ~6.5% πλάτους με fallback για adaptive/vector icon) μέσω `FileProvider` (`gr.meraproti.app.fileprovider`, `cacheDir/share/` με καθαρισμό παλιών `*.png`).

### Release Ετοιμότητα, CI & Τεκμηρίωση
- Ορισμός `versionCode = 1`, `versionName = "1.0.0"`.
- Ενεργοποίηση blocking Android Lint (`abortOnError = true`, `checkReleaseBuilds = true`), διόρθωση `RememberReturnType` στο `DayOneApp.kt`, και προσθήκη `lintRelease` + upload αναφορών στο [`.github/workflows/release.yml`](.github/workflows/release.yml).
- Προσθήκη instrumented tests ([`BackupResetAndShareInstrumentedTest.kt`](app/src/androidTest/kotlin/com/dayone/app/BackupResetAndShareInstrumentedTest.kt)) και CI emulator job (`connectedDebugAndroidTest`) στο [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).
- Ανασύνταξη του [`README.md`](README.md) και προσθήκη [`docs/MIGRATION_AND_RELEASE.md`](docs/MIGRATION_AND_RELEASE.md), [`docs/release.md`](docs/release.md) και [`docs/qa-checklist.md`](docs/qa-checklist.md).
