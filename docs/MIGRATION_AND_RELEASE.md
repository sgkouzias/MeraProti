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

Ο `SyncSnapshotCodec` (`v1.2.0`) εφαρμόζει το ίδιο invariant (`FeedingType.allowsSupplementMl`) με τα `DayOneValidator`, `GoogleSheetsValidationHelpers` και `BackupZipUseCase`:

- **Καθαρισμός πριν την αποθήκευση/merge:** Κάθε εγγραφή `FeedingType.BREAST` με θετικό `amountMl` (`> 0`) στο `meraproti-sync.json` καθαρίζεται ρητά σε `amountMl = null` (με καταμέτρηση `sanitizedBreastMlCount`), ενώ στις τοπικές εγγραφές/imports απορρίπτεται αυστηρά με `ValidationError.BREAST_FEEDING_ML_NOT_ALLOWED`.
- **Συμβατότητα παλαιών snapshots/DB:** Τυχόν τιμές `amountMl = 0` σε `BREAST` εγγραφές κανονικοποιούνται σε `null` μέσω `FeedingSlot.sanitizeForPersistence()`, ενώ το mapping παλαιών γραμμών βάσης (`FeedingSlotEntity.toDomain()`) αποκρύπτει με ασφάλεια τυχόν legacy `ml` χωρίς crash.
