# Πολιτική Ασφάλειας — Μέρα Πρώτη (`gr.meraproti.app`)

## Υποστηριζόμενες εκδόσεις (Supported Versions)

| Έκδοση | Κατάσταση υποστήριξης |
| --- | --- |
| `1.2.x` (τρέχουσα `1.2.7`, `main`) | Ενεργή υποστήριξη ασφάλειας |
| Παλαιότερα builds (`com.dayone.app`) | Μη υποστηριζόμενα — συνιστάται μετάβαση σε `gr.meraproti.app` |

## Αναφορά ευπάθειας

Αν εντοπίσετε πρόβλημα ασφάλειας ή ιδιωτικότητας:

1. **Μην ανοίξετε δημόσιο GitHub Issue** με λεπτομέρειες εκμετάλλευσης.
2. Χρησιμοποιήστε **GitHub Security Advisories** (καρτέλα **Security → Report a vulnerability** στο αποθετήριο) ώστε η αναφορά να παραμείνει ιδιωτική.
3. Συμπεριλάβετε την έκδοση (`versionName` / `versionCode`), έκδοση Android, βήματα αναπαραγωγής και εκτιμώμενο αντίκτυπο.

## Μοντέλο ασφάλειας & ιδιωτικότητας

- **Offline-first (μηδενικό `INTERNET` permission)**: το manifest δεν δηλώνει άδεια `INTERNET` ή `POST_NOTIFICATIONS`. Επίσης ισχύει `android:allowBackup="false"` με ρητή εξαίρεση των `datastore/backup_settings.preferences_pb` και `datastore/drive_sync_settings.preferences_pb` στα `backup_rules.xml` και `data_extraction_rules.xml`.
- **Προαιρετικός συγχρονισμός γονέων (Google Drive SAF, `v1.2.0`)**: default OFF, χρησιμοποιεί ξεχωριστό αρχείο `meraproti-sync.json` (ποτέ ωμά `*.db`/`-wal`/`-shm` και ποτέ φωτογραφίες), σκληρό recursive-descent parser (`SyncSnapshotCodec`: αυστηρό UTF-8, όρια μεγέθους/βάθους/πλήθους, allowlists κλειδιών, καθαρισμός `ml` σε εγγραφές `breast`), ντετερμινιστικό merge `(revision, deviceId)` με tombstones 90 ημερών, αυτόματο τοπικό backup `.zip` πριν το πρώτο merge και **optimistic re-read (SHA-256)** πριν από κάθε εγγραφή.
- **Plaintext-first backups (χωρίς κρυπτογράφηση)**: τα αρχεία `.zip`, `.xlsx` και `.csv` αποθηκεύονται συνειδητά **μη κρυπτογραφημένα** για διαφάνεια, διαλειτουργικότητα και ανάκτηση χωρίς κωδικό. Αν επιλέξετε φάκελο SAF που συγχρονίζεται σε cloud πάροχο (π.χ. Google Drive / Nextcloud), τα plaintext `.zip` ενδέχεται να ανέβουν εκτός συσκευής.
- **Αντιγραφή στο πρόχειρο**: τα κείμενα σύνοψης επισημαίνονται ως ευαίσθητα (`EXTRA_IS_SENSITIVE` σε API 33+ / compat extra σε παλαιότερες εκδόσεις) με best-effort αυτόματη εκκαθάριση μετά από 60″ (και κατά το reset) **μόνο** εφόσον το περιεχόμενο ταυτίζεται με αυτό που αντέγραψε η εφαρμογή.
- **`FileProvider` & κοινοποίηση PNG**: το `gr.meraproti.app.fileprovider` είναι `android:exported="false"`, `grantUriPermissions="true"` και περιορισμένο αυστηρά στους φακέλους `filesDir/exports/` και `cacheDir/share/` (`file_paths.xml`). Παράγονται μοναδικά ονόματα PNG (`timestamp` + `nonce`), τα share choosers μεταδίδουν read-only `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`, υποστηρίζεται προαιρετική εξαίρεση ονόματος και σημειώσεων (κείμενο, αντιγραφή & PNG), **exact προεπισκόπηση/επιβεβαίωση τόσο για summary όσο και για chart PNG** (χωρίς εγγραφή στο δίσκο σε ακύρωση) και ξεχωριστή διατήρηση/εκκαθάριση για `summary_*` και `chart_*` PNGs.
- **Σκληρή επικύρωση εισαγωγών, rollback & μη καταστροφικές εγγραφές**: allowlist & απόρριψη διπλότυπων/άγνωστων/directory entries στα backup `.zip` (`profile_settings.json <= 256 KB` με αυστηρή αποκωδικοποίηση UTF-8 `CodingErrorAction.REPORT`), απόρριψη διπλότυπων/μη ασφαλών διαδρομών στα `.xlsx` (`<= 128` entries), allowlist πεδίων JSON schema v1 (απόρριψη unknown keys), όριο βάθους JSON (`32`), απόρριψη διπλότυπων κλειδιών, raw control chars (`< 0x20`) και ασύζευκτων UTF-16 surrogates, αυστηρός ακέραιος έλεγχος `backupSchemaVersion`, εύρος έτους γέννησης (`2000..(τρέχον έτος + 1)`), έλεγχος JPEG magic bytes (`FF D8 FF`) και ασφαλών διαστάσεων/μεγέθους (`10 MB`, `16.384 px`, `64 MP`) πριν από το decode, upfront έλεγχοι μεγέθους (φωτογραφία, ασυμπίεστο μέγεθος, `BoundedOutputStream`, `OpenableColumns.SIZE`), μη καταστροφικές εγγραφές (μοναδικό όνομα τοπικών αρχείων / άρνηση αντικατάστασης μη κενού SAF προορισμού), lossless apostrophe-safe εξουδετέρωση CSV formulas (`=`, `+`, `-`, `@`, `\t`, `\r` και προηγούμενοι απόστροφοι), exact rollback Room + DataStore + staged photo (και σε ακύρωση coroutine), διατήρηση άδειας `treeUri` για retry εξωτερικής διαγραφής στο reset και όρια πεδίων (όνομα `<= 80`, σημείωση `<= 500`, slots/ημέρα `<= 48`, απαγόρευση `ml` σε μητρικό θηλασμό, βάρος `250 – 25.000 g`, ύψος `30 – 150 cm`).
- **Εύρος διανομής**: η εφαρμογή διανέμεται ως υπογεγραμμένο APK (GitHub Releases) και ως Android App Bundle (`app-release.aab`) έτοιμο για διάθεση στο Google Play, με δημόσια πολιτική απορρήτου στο [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md).

## Επαλήθευση Release (Release Verification)

- Το [`.github/workflows/release.yml`](.github/workflows/release.yml) επιβάλλει στα release tags (`vX.Y.Z`) τη ρητή σειρά 4 jobs (`verify-build` → `connected-tests` → `build-release` → `publish-release`):
  1. `verify-build`: έλεγχος αντιστοίχισης **tag–`versionName`**, `testDebugUnitTest`, blocking `lintDebug` και `lintRelease`, `compileDebugAndroidTestKotlin` και `assembleDebug`.
  2. `connected-tests` (`needs: [verify-build]`): `connectedDebugAndroidTest` σε emulator με upload διαγνωστικού report (`if: always()`).
  3. `build-release` (`needs: [verify-build, connected-tests]`, `contents: read`): `assembleRelease`, `apksigner verify --verbose --print-certs`, `bundleRelease`, `jarsigner -verify`, έλεγχος `mapping.txt` και δημιουργία/επαλήθευση `SHA256SUMS.txt` για APK & AAB.
  4. `publish-release` (`needs: [verify-build, connected-tests, build-release]`, `contents: write`, μόνο σε tags `v*.*.*`): επανα-επαλήθευση `SHA256SUMS.txt` και δημοσίευση με `gh release create` (ή `gh release upload --clobber` αν το release υπάρχει ήδη).
- Τα instrumented tests (`connectedDebugAndroidTest`, συμπεριλαμβανομένων των `FileProvider` URI grant/revoke checks) εκτελούνται τόσο στο [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) όσο και ως υποχρεωτικό gate στο [`.github/workflows/release.yml`](.github/workflows/release.yml), με upload report (`app/build/reports/androidTests/connected/debug/` και `app/build/outputs/androidTest-results/connected/**/*.xml`) με `if: always()`.
- Ο έλεγχος SHA-256 checksum (`SHA256SUMS.txt`), το SHA-256 fingerprint του πιστοποιητικού release και το device QA τεκμηριώνονται στα [`docs/release.md`](docs/release.md) και [`docs/qa-checklist.md`](docs/qa-checklist.md).

## Πολιτική GitHub Actions, Pinning & CodeQL

- **Permissions**: τα workflows χρησιμοποιούν ελάχιστα δικαιώματα (`contents: read` στο `build-apk.yml`, `contents: write` μόνο στο `release.yml` για τη δημοσίευση GitHub Release).
- **Ενημερώσεις εξαρτήσεων**: το [`.github/dependabot.yml`](.github/dependabot.yml) ελέγχει εβδομαδιαία για ενημερώσεις **Gradle** και **GitHub Actions**.
- **Action Pinning Policy**: τα workflows χρησιμοποιούν επί του παρόντος major tags (π.χ. `actions/checkout@v7`, `gradle/actions/setup-gradle@v4`) σε συνδυασμό με Dependabot, ώστε να αποφεύγονται μη επαληθευμένα hardcoded SHA. Σε μελλοντική αναθεώρηση release-critical workflows συνιστάται pinning σε **πλήρη commit SHA** συνοδευόμενο από σχόλιο έκδοσης (π.χ. `# v7.x.y`), με αυτόματη ανανέωση από Dependabot.
- **CodeQL (προαιρετικό)**: για αποθετήρια όπου είναι ενεργοποιημένο το GitHub Code Scanning, μπορεί να προστεθεί ξεχωριστό workflow `codeql.yml` για `java-kotlin` (manual/scheduled/PR). Δεν ενεργοποιείται εκ προοιμίου ώστε να μην αποτυγχάνει το CI σε περιβάλλοντα χωρίς Code Scanning.
