# Changelog

Όλες οι σημαντικές αλλαγές της εφαρμογής **Μέρα Πρώτη** (`gr.meraproti.app`) καταγράφονται εδώ.

## [Unreleased]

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
