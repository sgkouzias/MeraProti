# Μετανάστευση, Υπογραφή & Release (`gr.meraproti.app`)

Αναλυτικές οδηγίες αναβάθμισης, μετανάστευσης δεδομένων και υπογραφής release εκδόσεων για τη **Μέρα Πρώτη**.

## 1. Αυτόματη τοπική αναβάθμιση (Room Migrations)

Όταν εγκαθίσταται νεότερη έκδοση με το ίδιο `applicationId` (`gr.meraproti.app`) και το **ίδιο κλειδί υπογραφής**, η βάση `dayone.db` αναβαθμίζεται αυτόματα επί τόπου μέσω των Room migrations (`v1 → v7`: `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `MIGRATION_4_5`, `MIGRATION_5_6`, `MIGRATION_6_7`), διατηρώντας όλες τις καταγραφές, τα διαστήματα ταΐσματος και το προφίλ νεογνού.

> Το εσωτερικό Kotlin `namespace` παραμένει `com.dayone.app` για συμβατότητα με τα εξαγόμενα Room schemas (`1.json`–`7.json`).

## 2. Χειροκίνητη μετανάστευση (αλλαγή `applicationId`, συσκευής ή keystore)

Επειδή η εφαρμογή είναι offline-first (με προαιρετικό Google Drive SAF συγχρονισμό `meraproti-sync.json` χωρίς φωτογραφίες, και χωρίς server/λογαριασμό), η μεταφορά από την παλαιότερη έκδοση `com.dayone.app`, από άλλη συσκευή ή κατά την αλλαγή κλειδιού υπογραφής γίνεται με 4 βήματα:

1. **Export**: Στην παλιά εγκατάσταση ανοίξτε **«Διαχείριση Δεδομένων»** (από την αρχική οθόνη, το top bar του ημερολογίου ή το **Προφίλ**) και εξάγετε **`.zip`** (από τη **Μέρα Πρώτη**, για πλήρες αντίγραφο) ή **`.xlsx` / `.csv`** (από το παλιό `com.dayone.app`, μόνο για το ιστορικό και τα ταΐσματα) εκτός φακέλου εφαρμογής.
2. **Εγκατάσταση**: Εγκαταστήστε τη **Μέρα Πρώτη** (`gr.meraproti.app`).
3. **Import με προεπισκόπηση**: Επιλέξτε το `.zip`, `.xlsx` ή `.csv`, ελέγξτε την προεπισκόπηση, διαλέξτε στρατηγική (`Merge/Upsert` ή `Replace All`) και — για `.zip` — αν θα επαναφερθούν προφίλ, ρυθμίσεις και φωτογραφία.
4. **Έλεγχος**: Επαληθεύστε ημερήσιες καταγραφές, ζυγίσεις, ταΐσματα και προφίλ πριν διαγράψετε την παλιά εγκατάσταση.

## 3. Σύγκρουση υπογραφής (`debug` vs `release` / διαφορετικό keystore)

Το Android δεν επιτρέπει αναβάθμιση επί τόπου όταν το `applicationId` είναι ίδιο (`gr.meraproti.app`) αλλά το κλειδί υπογραφής διαφέρει (π.χ. μετάβαση από CI `debug` APK σε υπογεγραμμένο `release` APK):

1. Δημιουργήστε πλήρες **`.zip` backup** (ή εξαγωγή ιστορικού).
2. Απεγκαταστήστε την υπάρχουσα εφαρμογή.
3. Εγκαταστήστε το νέο APK.
4. Εισαγάγετε το backup με προεπισκόπηση και ελέγξτε τα δεδομένα.

## 4. Τοπική υπογραφή Release & GitHub Actions Secrets

Κανένα keystore δεν αποθηκεύεται στο αποθετήριο — κρατήστε το `.jks` / `.keystore` εκτός repo με ασφαλές αντίγραφο.

### Τοπικές μεταβλητές περιβάλλοντος (`app/build.gradle.kts`)
- `MERAPROTI_KEYSTORE_PATH`: απόλυτη διαδρομή προς το `.jks` / `.keystore`
- `MERAPROTI_KEYSTORE_PASSWORD`: κωδικός keystore
- `MERAPROTI_KEY_ALIAS`: alias κλειδιού
- `MERAPROTI_KEY_PASSWORD`: κωδικός κλειδιού

Αν λείπουν, το `./gradlew assembleRelease` παράγει ανυπόγραφο minified APK για έλεγχο R8/ProGuard.

### GitHub Secrets για [`.github/workflows/release.yml`](../.github/workflows/release.yml)
Σε push tag `v*.*.*` (ή `workflow_dispatch`), το workflow επιβάλλει τη ρητή σειρά 4 jobs (`verify-build` → `connected-tests` → `build-release` → `publish-release`):
- `verify-build`: έλεγχος αντιστοίχισης tag–`versionName` στα tags, `testDebugUnitTest`, blocking `lintDebug` και `lintRelease`, `compileDebugAndroidTestKotlin` και `assembleDebug`.
- `connected-tests` (`needs: [verify-build]`): `connectedDebugAndroidTest` σε emulator (με εκτύπωση `<failure>`/`<error>` XML πριν το upload των reports σε αποτυχία).
- `build-release` (`needs: [verify-build, connected-tests]`, `contents: read`): υπογράφει το `app-release.apk` (`apksigner verify`), χτίζει και επαληθεύει το `app-release.aab` (`bundleRelease`, `jarsigner -verify`, `mapping.txt`), παράγει/επαληθεύει `SHA256SUMS.txt` και ανεβάζει τα workflow artifacts `meraproti-release-apk` και `meraproti-release-aab`.
- `publish-release` (`needs: [verify-build, connected-tests, build-release]`, `contents: write`, μόνο σε tags `v*.*.*`): κατεβάζει τα verified artifacts, επαληθεύει ξανά τα `SHA256SUMS.txt` και δημοσιεύει GitHub Release (`gh release create` για νέο release ή `gh release upload --clobber` αν το release υπάρχει ήδη).

Κανένα public release δεν δημοσιεύεται πριν περάσουν όλα τα gates του ίδιου commit. Τα signing secrets που απαιτούνται στο `build-release`:
- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

> Σημείωση: η εφαρμογή διανέμεται ως υπογεγραμμένο APK (GitHub Releases) και ως Android App Bundle (`app-release.aab`) έτοιμο για Google Play, με δημόσια πολιτική απορρήτου στο [`PRIVACY_POLICY.md`](../PRIVACY_POLICY.md). Για έλεγχο `SHA256SUMS.txt`, fingerprint πιστοποιητικού και device QA, ανατρέξτε στα [`docs/release.md`](release.md) και [`docs/qa-checklist.md`](qa-checklist.md).

## 5. Snapshot Import & Sync (`v1.2.0`) — Κανόνας `breast`/`ml`

Ο `SyncSnapshotCodec` (`v1.2.0`) εφαρμόζει το ίδιο invariant (`FeedingType.allowsSupplementMl`) με τα `DayOneValidator`, `SpreadsheetValidationHelpers` και `BackupZipUseCase`:

- **Καθαρισμός πριν την αποθήκευση/merge:** Κάθε εγγραφή `FeedingType.BREAST` με θετικό `amountMl` (`> 0`) στο `meraproti-sync.json` καθαρίζεται ρητά σε `amountMl = null` (με καταμέτρηση `sanitizedBreastMlCount`), ενώ στις τοπικές εγγραφές/imports απορρίπτεται αυστηρά με `ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED`.
- **Συμβατότητα παλαιών snapshots/DB:** Τυχόν τιμές `amountMl = 0` σε `BREAST` εγγραφές κανονικοποιούνται σε `null` μέσω `FeedingSlot.sanitizeForPersistence()`, ενώ το mapping παλαιών γραμμών βάσης (`FeedingSlotEntity.toDomain()`) αποκρύπτει με ασφάλεια τυχόν legacy `ml` χωρίς crash.

## 6. Αρχιτεκτονική Διαχείρισης Δεδομένων & Αντιστοίχιση (`v1.2.9`)

Στην έκδοση `v1.2.9` (`versionCode = 37`) τα ιστορικά ονόματα `GoogleSheetsSync*` μετονομάστηκαν και διασπάστηκαν σε σαφείς ευθύνες χωρίς αλλαγή συμπεριφοράς, σχήματος βάσης ή format αρχείων:

| Παλιό όνομα (`<= v1.2.8`) | Νέο όνομα (`v1.2.9`) | Ευθύνη |
| --- | --- | --- |
| `ui/sheets/GoogleSheetsSyncScreen.kt` | `ui/datamanagement/DataManagementScreen.kt`, `DataManagementSections.kt`, `DataManagementResetDialogs.kt` | Οθόνη «Διαχείριση Δεδομένων», κάρτες εξαγωγής/εισαγωγής/reset και διάλογοι επιβεβαίωσης |
| `ui/sheets/GoogleSheetsSyncViewModel.kt` | `ui/datamanagement/DataManagementUiState.kt`, `DataManagementViewModel.kt` | Αμετάβλητη κατάσταση UI και συντονισμός export/import/backup/sync/reset με ατομικό `tryStartWork()` |
| `ui/sheets/GoogleSheetsImportPreviewCard.kt` | `ui/datamanagement/DataManagementImportPreviewCard.kt` | Προεπισκόπηση εισαγωγής `.zip`/`.xlsx`/`.csv` και επιλογή στρατηγικής |
| `ui/sheets/BackupAutomationCard.kt` | `ui/datamanagement/BackupAutomationCard.kt` | Κάρτα υπενθύμισης backup & αυτόματου SAF `.zip` |
| `ui/sheets/DriveSyncCard.kt` (`DriveSyncCard`, `DriveSyncOptInDialog`, `DriveSyncWarningBanner`) | `ui/datamanagement/CloudSyncCard.kt` (`CloudSyncCard`, `CloudSyncOptInDialog`, `CloudSyncWarningBanner`) | Κάρτα/διάλογος opt-in συγχρονισμού (`meraproti-sync.json`) και banner προειδοποίησης (διατηρούνται ίδια test tags) |
| `domain/sync/DriveSyncCoordinator.kt` (`DriveSyncRuntimeState`) | `domain/sync/CloudSyncCoordinator.kt` (`CloudSyncRuntimeState`) | Συντονισμός 5 βημάτων συγχρονισμού (`ON_RESUME` cooldown `60″`, single-flight guard, debounce `15″`, SHA-256 optimistic re-read, προ-sync `.zip`) |
| `domain/sync/RecordMergeEngine.kt` | `domain/sync/SyncMergeEngine.kt` | Ντετερμινιστικό merge ανά `UUID` / `revision` / `deviceId`, tombstones 90 ημερών και καθαρισμός `breast`/`ml` |
| `domain/sync/SyncSettingsStore.kt` | `domain/sync/SyncSettingsStore.kt` (διατηρήθηκε) | Συμβόλαιο ρυθμίσεων cloud SAF sync (ξεχωριστό από backup DataStore) |
| `data/local/GoogleSheetsFileManager.kt` (`ExportedSheetsFile`) | `data/local/ArchiveBackupManager.kt` (`ExportedArchiveFile`) | Μη καταστροφική εγγραφή, verification read-back, `FileProvider` intents και bounded imports (25 MB) |
| `domain/backup/SheetsExportGateway.kt` | `domain/backup/ArchiveBackupGateway.kt` | Αφαίρεση I/O εξαγωγών/αντιγράφων για unit testability |
| `domain/usecase/SyncGoogleSheetsUseCase.kt` | `domain/usecase/SpreadsheetHistoryUseCase.kt` | Use case εξαγωγής/εισαγωγής ιστορικού `.xlsx`/`.csv` |
| `domain/sheets/GoogleSheetsCodec.kt`, `GoogleSheetsCsvCodec.kt`, `GoogleSheetsXlsxCodec.kt`, `GoogleSheetsValidationHelpers.kt`, `GoogleSheetsModels.kt` | `domain/spreadsheet/SpreadsheetExportFormatter.kt`, `SpreadsheetCsvCodec.kt`, `SpreadsheetXlsxCodec.kt`, `SpreadsheetValidationHelpers.kt`, `SpreadsheetModels.kt` | Facade και codecs `.xlsx`/`.csv`, formula neutralization, XXE-hardened XML parsing, domain bounds και schema (`SpreadsheetSchema`) |
| `DayOneRoute.GoogleSheetsSync` | `DayOneRoute.DataManagement` | Route «Διαχείριση Δεδομένων» με serialization token `"data_management"` |
| `DriveSyncOnResumeEffect` | `CloudSyncOnResumeEffect` | Lifecycle `ON_RESUME` observer με κοινό cooldown & single-flight guard |

### Compatibility Shim & Κρίσιμα Invariants
- **Legacy Route Shim:** Το `decodeDayOneRoute` στο `DayOneRoute.kt` δέχεται τόσο `"data_management"` όσο και το παλαιό token `"google_sheets_sync"` (από saved state εκδόσεων `<= v1.2.8`), αποδίδοντας και τα δύο στο `DayOneRoute.DataManagement`.
- **Αμετάβλητα Invariants:** Ο διαχωρισμός του `meraproti-sync.json` από τα backup `.zip`, η εξαίρεση φωτογραφιών από sync, τα ελληνικά ονόματα φύλλων/στηλών (`Ημερήσια_Σύνοψη`, `Χρονικά_Διαστήματα_Ταΐσματος`), το Room schema (`v1`–`v7`), το `ml` disallow στον μητρικό θηλασμό και όλα τα security/CI gates παραμένουν πλήρως ανέπαφα.

## 7. Κανόνες Ασφαλούς Πλοήγησης Sweep (`v1.2.13`)

Η έκδοση `v1.2.13` (`versionCode = 41`) εισάγει το κοινό `ui/components/DayOneSweepGestures.kt` με συντηρητικά κατώφλια ώστε η πλοήγηση με sweep να λειτουργεί συμπληρωματικά χωρίς ακούσιες μεταβάσεις ή απώλεια δεδομένων:

- **Κατώφλια οριζόντιου sweep (ημέρες / μήνες):** dead zone `40.dp` (σκληρό όριο ανεξαρτήτως ταχύτητας, ασφαλές για `fontScale 1.5f`), αναλογικό όριο απόστασης `20%` πλάτους clamped σε `64–96.dp`, ταχύτητα flick `450.dp/s` (ίδια φορά με `totalDx`), λόγος κυριαρχίας άξονα `1.6x` (άμεση παραχώρηση σε κάθετο scroll) και απόρριψη multi-touch.
- **Προστασία Edge-to-Edge System Back & IME:** ζώνη αποκλεισμού άκρων `maxOf(24.dp, WindowInsets.systemGestures)` αριστερά/δεξιά· στο `DayEntryScreen` το sweep απενεργοποιείται όταν το πληκτρολόγιο (IME) ή κάποιος διάλογος είναι ανοιχτός, ενώ παραμένει ενεργό στο `view_only` για read-only περιήγηση. Διατηρούνται πάντα ορατά τα κουμπιά `<` / `>` / `←` και «Σήμερα».
- **Αυστηρό όριο μήνα γέννησης (Birth-Month Clamp):** στο `CalendarScreen` (`ClassicMonthlyCalendarCard`) το sweep δεσμεύεται από το `canNavigatePreviousMonth` (χωρίς μετάβαση πριν από τον μήνα γέννησης) και απενεργοποιείται κατά τη λειτουργία πολλαπλής επιλογής ημερών (`isSelectionMode`) ή όταν η οθόνη δεν είναι ενεργή.
- **Κάθετο swipe-down μόνο σε μη-καταστροφικές προεπισκοπήσεις:** ενεργό μέσω `PointerEventPass.Final` (dead zone `44.dp`, απόσταση `72.dp`, ταχύτητα `500.dp/s`, λόγος `1.6x`, μόνο όταν το scroll ξεκινά και παραμένει στο `0`) αποκλειστικά στα `SummaryShareDialog`, `DaySummaryShareFormatDialog`, `SummarySharePreviewDialog` και `ChartSharePreviewDialog`.
- **Ρητές εξαιρέσεις:** **κανένα** swipe-to-delete στα slots ταΐσματος, **κανένα** swipe-down σε dialogs εισαγωγής/επικύρωσης (`FeedingSlotDialog`), σύγκρουσης ή καταστροφικού reset, καμία παρεμβολή στο οριζόντιο scroll/scrubbing των γραφημάτων ή στα πεδία με `imePadding()`, και **κανένα** sweep για εναλλαγή `view_only` ή θέματος.
