# Πολιτική Ασφάλειας — Μέρα Πρώτη (`gr.meraproti.app`)

## Υποστηριζόμενες εκδόσεις (Supported Versions)

| Έκδοση | Κατάσταση υποστήριξης |
| --- | --- |
| `1.0.x` (τρέχουσα `1.0.1`, `main`) | Ενεργή υποστήριξη ασφάλειας |
| Παλαιότερα builds (`com.dayone.app`) | Μη υποστηριζόμενα — συνιστάται μετάβαση σε `gr.meraproti.app` |

## Αναφορά ευπάθειας

Αν εντοπίσετε πρόβλημα ασφάλειας ή ιδιωτικότητας:

1. **Μην ανοίξετε δημόσιο GitHub Issue** με λεπτομέρειες εκμετάλλευσης.
2. Χρησιμοποιήστε **GitHub Security Advisories** (καρτέλα **Security → Report a vulnerability** στο αποθετήριο) ώστε η αναφορά να παραμείνει ιδιωτική.
3. Συμπεριλάβετε την έκδοση (`versionName` / `versionCode`), έκδοση Android, βήματα αναπαραγωγής και εκτιμώμενο αντίκτυπο.

## Μοντέλο ασφάλειας & ιδιωτικότητας

- **100% Offline**: το manifest δεν δηλώνει άδεια `INTERNET` ή `POST_NOTIFICATIONS`. Επίσης ισχύει `android:allowBackup="false"` με ρητή εξαίρεση του `datastore/backup_settings.preferences_pb` στα `backup_rules.xml` και `data_extraction_rules.xml`.
- **Plaintext-first backups (χωρίς κρυπτογράφηση)**: τα αρχεία `.zip`, `.xlsx` και `.csv` αποθηκεύονται συνειδητά **μη κρυπτογραφημένα** για διαφάνεια, διαλειτουργικότητα και ανάκτηση χωρίς κωδικό. Αν επιλέξετε φάκελο SAF που συγχρονίζεται σε cloud πάροχο (π.χ. Google Drive / Nextcloud), τα plaintext `.zip` ενδέχεται να ανέβουν εκτός συσκευής.
- **Αντιγραφή στο πρόχειρο**: τα κείμενα σύνοψης επισημαίνονται ως ευαίσθητα (`EXTRA_IS_SENSITIVE` σε API 33+ / compat extra σε παλαιότερες εκδόσεις) με best-effort αυτόματη εκκαθάριση μετά από 60″ (και κατά το reset) **μόνο** εφόσον το περιεχόμενο ταυτίζεται με αυτό που αντέγραψε η εφαρμογή.
- **`FileProvider` & κοινοποίηση PNG**: το `gr.meraproti.app.fileprovider` είναι `android:exported="false"`, `grantUriPermissions="true"` και περιορισμένο αυστηρά στους φακέλους `filesDir/exports/` και `cacheDir/share/` (`file_paths.xml`). Παράγονται μοναδικά ονόματα PNG (`timestamp` + `nonce`), τα share choosers μεταδίδουν read-only `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`, υποστηρίζεται προαιρετική εξαίρεση ονόματος και σημειώσεων (κείμενο, αντιγραφή & PNG), προεπισκόπηση/επιβεβαίωση για chart PNG και ξεχωριστή διατήρηση/εκκαθάριση για `summary_*` και `chart_*` PNGs.
- **Σκληρή επικύρωση εισαγωγών (Import Validation)**: allowlist & απόρριψη διπλότυπων/άγνωστων/directory entries στα backup `.zip` (`profile_settings.json <= 256 KB`), απόρριψη διπλότυπων/μη ασφαλών διαδρομών στα `.xlsx` (`<= 128` entries), όριο βάθους JSON (`32`), απόρριψη διπλότυπων κλειδιών και αυστηρός ακέραιος έλεγχος `backupSchemaVersion`, έλεγχος JPEG magic bytes (`FF D8 FF`) και ασφαλών διαστάσεων/μεγέθους (`10 MB`, `16.384 px`, `64 MP`) πριν από το decode, εξουδετέρωση CSV formulas (`=`, `+`, `-`, `@`, `\t`, `\r`) και όρια πεδίων (όνομα `<= 80`, σημείωση `<= 500`, slots/ημέρα `<= 48`, βάρος `250 – 25.000 g`).

## Επαλήθευση Release (Release Verification)

- Το [`.github/workflows/release.yml`](.github/workflows/release.yml) εκτελεί στα release tags (`vX.Y.Z`): έλεγχο αντιστοίχισης **tag–`versionName`**, `testDebugUnitTest`, blocking `lintDebug` και `lintRelease`, `assembleRelease` και έλεγχο ακεραιότητας υπογραφής με **`apksigner verify --verbose --print-certs`**.
- Τα instrumented tests (`connectedDebugAndroidTest`, συμπεριλαμβανομένων των `FileProvider` URI grant/revoke checks) εκτελούνται στο [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).
- Ο χειροκίνητος έλεγχος SHA-256 fingerprint του πιστοποιητικού release και το device QA τεκμηριώνονται στα [`docs/release.md`](docs/release.md) και [`docs/qa-checklist.md`](docs/qa-checklist.md).

## Πολιτική GitHub Actions, Pinning & CodeQL

- **Permissions**: τα workflows χρησιμοποιούν ελάχιστα δικαιώματα (`contents: read` στο `build-apk.yml`, `contents: write` μόνο στο `release.yml` για τη δημοσίευση GitHub Release).
- **Ενημερώσεις εξαρτήσεων**: το [`.github/dependabot.yml`](.github/dependabot.yml) ελέγχει εβδομαδιαία για ενημερώσεις **Gradle** και **GitHub Actions**.
- **Action Pinning Policy**: τα workflows χρησιμοποιούν επί του παρόντος major tags (π.χ. `actions/checkout@v4`, `gradle/actions/setup-gradle@v4`) σε συνδυασμό με Dependabot, ώστε να αποφεύγονται μη επαληθευμένα hardcoded SHA. Σε μελλοντική αναθεώρηση release-critical workflows συνιστάται pinning σε **πλήρη commit SHA** συνοδευόμενο από σχόλιο έκδοσης (π.χ. `# v4.x.y`), με αυτόματη ανανέωση από Dependabot.
- **CodeQL (προαιρετικό)**: για αποθετήρια όπου είναι ενεργοποιημένο το GitHub Code Scanning, μπορεί να προστεθεί ξεχωριστό workflow `codeql.yml` για `java-kotlin` (manual/scheduled/PR). Δεν ενεργοποιείται εκ προοιμίου ώστε να μην αποτυγχάνει το CI σε περιβάλλοντα χωρίς Code Scanning.
