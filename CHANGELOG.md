# Changelog

Όλες οι σημαντικές αλλαγές της εφαρμογής **Μέρα Πρώτη** (`gr.meraproti.app`) καταγράφονται εδώ.

## [Unreleased]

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
