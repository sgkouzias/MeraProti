# Changelog

Όλες οι σημαντικές αλλαγές της εφαρμογής **Μέρα Πρώτη** (`gr.meraproti.app`) καταγράφονται εδώ.

## [Unreleased]

### Κοινοποίηση, Ιδιωτικότητα & Προεπισκόπηση (Batch B)
- Προαιρετική εξαίρεση **Ονόματος** και **Σημειώσεων** στον διάλογο κοινοποίησης (ισχύει για προεπισκόπηση, αντιγραφή, compact κείμενο και κάρτες PNG σε Ημέρα, Μήνα και Επιλεγμένες ημέρες).
- Μοναδικά ονόματα αρχείων PNG (`timestamp` + `nonce`) ώστε γρήγορες διαδοχικές κοινοποιήσεις να μη διαγράφουν αρχεία που δεν έχουν διαβαστεί ακόμη, με ξεχωριστή διατήρηση/εκκαθάριση για `summary_*` και `chart_*` PNGs (και `cleanAllSharePngs` στο reset).
- Διάλογος **προεπισκόπησης & επιβεβαίωσης** για το chart PNG που εμφανίζει την ίδια ακριβώς εικόνα με το τελικό αρχείο PNG (με δυναμικό left gutter για αποφυγή περικοπής μεγάλων Y-axis labels).
- Ενιαίο helper για sensitive clipboard marking (`EXTRA_IS_SENSITIVE` / compat extra) και instrumented επαλήθευση πραγματικού `FileProvider` share intent & URI read grant.

### Σκληρότερο Validation & Import Edge Cases
- Backup `.zip`: αυστηρό allowlist (`history.xlsx`, `profile_settings.json`, `baby_photo.jpg`), απόρριψη unknown/duplicate (case-insensitive) και directory entries, όριο `256 KB` στο `profile_settings.json` και έλεγχος JPEG magic bytes πριν από το decode.
- `BackupJsonCodec`: όριο βάθους JSON (`32`), απόρριψη διπλότυπων κλειδιών, αυστηρός ακέραιος έλεγχος `backupSchemaVersion` (απόρριψη π.χ. `1.9` / `1.0`), και αυστηρός έλεγχος τύπων/τιμών σε `exportedAtEpochMs`, `profile` και `settings`.
- `GoogleSheetsXlsxCodec` & `GoogleSheetsCsvCodec`: απόρριψη διπλότυπων/μη ασφαλών `.xlsx` ZIP entries και καθαρό CSV round-trip για σημειώσεις που ξεκινούν με `=`, `+`, `-`, `@` (deneutralize μόνο όταν προηγείται formula trigger).
- Όρια πεδίων: μείωση ελάχιστου βάρους από `500 g` σε `250 g` για εξαιρετικά πρόωρα νεογνά, όριο ονόματος (`<= 80`, χωρίς control chars), σημείωσης (`<= 500`) και διαστημάτων ανά ημέρα (`<= 48`), με counters/error states στο UI.
- `AndroidBabyPhotoStore`: έλεγχος μεγέθους (`10 MB`), JPEG magic bytes, ασφαλών ορίων διαστάσεων/pixels και EXIF orientation πριν από την αποθήκευση.

### Docs Alignment & Repo Hygiene
- Ευθυγράμμιση `README.md`, `CHANGELOG.md` και `docs/` ώστε να αποτυπώνουν με ακρίβεια τη best-effort φύση του SAF rotation, του reset εξωτερικών/clipboard και των αυτοματοποιημένων ελέγχων release.
- Προσθήκη [`SECURITY.md`](SECURITY.md) (πολιτική αναφοράς ευπαθειών, plaintext-first μοντέλο, actions pinning & CodeQL policy) και [`.github/dependabot.yml`](.github/dependabot.yml) (εβδομαδιαία ενημέρωση Gradle & GitHub Actions).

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
