# Release & Keystore Runbook (`gr.meraproti.app`)

Πρακτικός οδηγός φύλαξης keystore, ελέγχου υπογραφής και δημοσίευσης νέας έκδοσης με tag `v*.*.*`.

## 1. Δημιουργία & Ασφαλής Φύλαξη Keystore

- **Μην αποθηκεύετε ποτέ** αρχεία `.jks`, `.keystore` ή κωδικούς μέσα στο αποθετήριο Git.
- Κρατήστε τουλάχιστον **δύο ανεξάρτητα offline αντίγραφα** του keystore και των κωδικών (π.χ. password manager + κρυπτογραφημένο εξωτερικό μέσο). Αν χαθεί το keystore, δεν επιτρέπεται αναβάθμιση επί τόπου σε υπάρχουσες εγκαταστάσεις.

```bash
# Δημιουργία νέου release keystore (μόνο μία φορά)
keytool -genkeypair -v \
  -keystore meraproti-release.jks \
  -alias meraproti \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

```bash
# Μετατροπή σε base64 (για GitHub Secret RELEASE_KEYSTORE_BASE64)
base64 -w 0 meraproti-release.jks > meraproti-release.jks.b64
```

## 2. Μεταβλητές Υπογραφής (Τοπικά vs GitHub Secrets)

| Σκοπός | Τοπικό env / Gradle property (`app/build.gradle.kts`) | GitHub Secret ([`release.yml`](../.github/workflows/release.yml)) |
| --- | --- | --- |
| Keystore | `MERAPROTI_KEYSTORE_PATH` | `RELEASE_KEYSTORE_BASE64` |
| Κωδικός keystore | `MERAPROTI_KEYSTORE_PASSWORD` | `RELEASE_STORE_PASSWORD` |
| Alias κλειδιού | `MERAPROTI_KEY_ALIAS` | `RELEASE_KEY_ALIAS` |
| Κωδικός κλειδιού | `MERAPROTI_KEY_PASSWORD` | `RELEASE_KEY_PASSWORD` |

## 3. Έλεγχος Υπογραφής & Checksum APK

```bash
# Επιθεώρηση πιστοποιητικού keystore
keytool -list -v -keystore meraproti-release.jks -alias meraproti

# Επαλήθευση υπογραφής release APK
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk

# Επαλήθευση SHA-256 checksum (από τον φάκελο που περιέχει app-release.apk και SHA256SUMS.txt)
sha256sum -c SHA256SUMS.txt
```

## 4. Διαδικασία Release (`v*.*.*`)

### Κανόνας σειράς δημοσίευσης (Release Gate Guardrail)

> **Πρώτα πράσινο CI του release commit (συμπεριλαμβανομένου του `connectedDebugAndroidTest`), μετά `git tag` / `gh release create`.**

Μην εκτελείτε χειροκίνητο `gh release create` πριν ολοκληρωθούν πράσινα όλα τα gates του ίδιου commit. Το [`.github/workflows/release.yml`](../.github/workflows/release.yml) επιβάλλει τη ρητή σειρά `verify-build` → `connected-tests` → `build-release` → `publish-release`, όπου το job δημοσίευσης έχει `needs: [verify-build, connected-tests, build-release]`.

1. Ενημερώστε `versionCode` (αύξηση κατά `+1`) και `versionName` (`X.Y.Z`) στο [`app/build.gradle.kts`](../app/build.gradle.kts).
2. Ενημερώστε το [`CHANGELOG.md`](../CHANGELOG.md) (μεταφορά αλλαγών από `[Unreleased]` σε `[X.Y.Z] — YYYY-MM-DD`).
3. Εκτελέστε τοπικά:
   ```bash
   ./gradlew testDebugUnitTest lintDebug lintRelease compileDebugAndroidTestKotlin assembleDebug assembleRelease
   ```
4. Ολοκληρώστε τους ελέγχους στο [`docs/qa-checklist.md`](qa-checklist.md) (ειδικά backup/restore, share σε Viber/Messenger και accessibility).
5. Κάντε commit στον κλάδο `main`, περιμένετε πράσινο CI ([`build-apk.yml`](../.github/workflows/build-apk.yml), συμπεριλαμβανομένου του `connected-tests` job).
6. Δημιουργήστε και στείλτε annotated tag:
   ```bash
   git tag -a vX.Y.Z -m "Μέρα Πρώτη vX.Y.Z"
   git push origin vX.Y.Z
   ```
7. Επιβεβαιώστε ότι το workflow [`release.yml`](../.github/workflows/release.yml) ολοκληρώθηκε πράσινο:
   - Το job `verify-build` επαληθεύει αντιστοίχιση tag–`versionName` και τρέχει `testDebugUnitTest`, blocking `lintDebug` και `lintRelease`, `compileDebugAndroidTestKotlin` και `assembleDebug`.
   - Το job `connected-tests` (`needs: [verify-build]`) τρέχει `connectedDebugAndroidTest` σε emulator (και εκτυπώνει `<failure>`/`<error>` XML πριν το upload των reports σε περίπτωση αποτυχίας).
   - Το job `build-release` (`needs: [verify-build, connected-tests]`, `contents: read`) τρέχει `assembleRelease` + `apksigner verify`, `bundleRelease` + `jarsigner -verify` + έλεγχο `mapping.txt`, παράγει/επαληθεύει `SHA256SUMS.txt` και ανεβάζει τα workflow artifacts `meraproti-release-apk` και `meraproti-release-aab`.
   - Μόνο εφόσον περάσουν και τα τρία παραπάνω gates, το job `publish-release` (`needs: [verify-build, connected-tests, build-release]`, `contents: write`) κατεβάζει τα verified artifacts, επαληθεύει τα `SHA256SUMS.txt` και δημοσιεύει το GitHub Release (`gh release create` για νέο release ή `gh release upload --clobber` αν το release υπάρχει ήδη).
   Κατεβάστε τα `app-release.apk`, `app-release.aab` και `SHA256SUMS.txt` από το GitHub Release, τρέξτε `sha256sum -c SHA256SUMS.txt` (`OK`), συγκρίνετε το SHA-256 fingerprint με το keystore σας και δοκιμάστε εγκατάσταση σε συσκευή.

> Η εφαρμογή διανέμεται ως υπογεγραμμένο APK (GitHub Releases) και ως Android App Bundle (`app-release.aab`) έτοιμο για Google Play, με δημόσια πολιτική απορρήτου στο [`PRIVACY_POLICY.md`](../PRIVACY_POLICY.md). Για το Google Play **Data safety**: η εφαρμογή είναι **offline-first** χωρίς server/λογαριασμό/analytics, με προαιρετικό (opt-in) συγχρονισμό μέσω κοινόχρηστου plaintext αρχείου (`meraproti-sync.json`, χωρίς φωτογραφίες) στο Google Drive του χρήστη μέσω SAF. Για μετανάστευση από `com.dayone.app`, επίλυση συγκρούσεων υπογραφής (`debug` vs `release`) και τον πίνακα αντιστοίχισης αρχιτεκτονικής `v1.2.9` (`GoogleSheetsSync*` → `DataManagement*` / `CloudSync*` / `ArchiveBackup*` / `Spreadsheet*`), δείτε [`docs/MIGRATION_AND_RELEASE.md`](MIGRATION_AND_RELEASE.md).
