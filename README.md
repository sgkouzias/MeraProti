<p align="center">
  <img src="assets/logo.png" alt="Λογότυπο Μέρα Πρώτη" width="112" />
</p>

# Μέρα Πρώτη

Offline-first εφαρμογή Android στα Ελληνικά για την καθημερινή παρακολούθηση νεογνού από την πρώτη ημέρα (`gr.meraproti.app`): θηλασμοί, συμπλήρωμα, πάνες, βάρος, γραφήματα και κοινοποιήσιμες συνόψεις.

**Android 8.0+ (API 26–36)** • **100% Offline** (χωρίς `INTERNET` / `POST_NOTIFICATIONS`) • **Ελληνικά** • **Kotlin & Jetpack Compose** • **Apache 2.0**

## Τι κάνει

- **Μηνιαίο ημερολόγιο**: επιγραφή **«Μέρα Πρώτη»** ευθυγραμμισμένη με τα χρώματα του λογοτύπου (WCAG AA σε light/dark), επισήμανση ημέρας γέννησης («Μέρα 1η»), 2η γραμμή θηλασμών με vector εικονίδια + αριθμό (`ic_feeding_breast`, `ic_feeding_supplement`, `ic_feeding_mixed`, χωρίς παρενθέσεις, παραλείποντας τα μηδενικά και πάντα ορατή όταν `total > 0`), επεξήγηση (legend) κάτω από το ημερολόγιο (`FlowRow`), προσβάσιμο `contentDescription` με πλήρη ελληνική ανάλυση, δυναμικό chip «Σήμερα» και πολλαπλή επιλογή ημερών.
- **Ημερήσια καταγραφή**: διαστήματα ταΐσματος (`BREAST`, `SUPPLEMENT`, `MIXED`) με σημειώσεις, αυτόματο άθροισμα `ml` & `ml/θηλ.`, πάνες και βάρος με carry-forward / `Δ`.
- **Γραφήματα χρονοσειρών**: διαδραστική προβολή για θηλασμούς, βάρος, συμπλήρωμα, `ml/θηλ.`, ουρήσεις και κενώσεις (`7 / 14 / 30 ημ.`, `Μήνας`).
- **Προφίλ, δεδομένα & υπενθυμίσεις**: στοιχεία νεογνού με τοπική φωτογραφία, ειδοποιήσεις νέων ρεκόρ, πρόσβαση στο **«Εξαγωγή & Ενημέρωση ιστορικού»** (ενότητα **«Διαχείριση δεδομένων & ιστορικού»**) και προαιρετικές υπενθυμίσεις backup **μόνο εντός εφαρμογής** (`7 / 14 / 30 ημ.`).
- **Θέμα & προσβασιμότητα**: φωτεινό & νυχτερινό θέμα (WCAG AA), ελληνική τυπογραφία με `tnum` αριθμούς, κίνηση και απτική ανάδραση.

## Κοινοποίηση

Και οι τρεις συνόψεις (**Ημέρας**, **Μήνα**, **Επιλεγμένων ημερών**) περιλαμβάνουν αυτόματα αναλυτική κατανομή των 3 ειδών θηλασμού όταν υπάρχουν επιμέρους δεδομένα (π.χ. *«Θηλασμοί: 8 (2 μητρικά, 2 συμπλήρωμα, 4 μικτοί)»* — παραλείποντας τα μηδενικά, χωρίς το πλεονάζον *«(με μητρικό γάλα)»*) και προσφέρουν κοινό διάλογο επιλογής με προαιρετική **εξαίρεση ονόματος και σημειώσεων** (ισχύει ταυτόχρονα για προεπισκόπηση, αντιγραφή, compact κείμενο και PNG):

| Μορφή | Περιγραφή | Λεπτομέρειες |
| --- | --- | --- |
| **Κείμενο (Compact)** | Φιλικό για στενά chat bubbles (Viber / Messenger) | Χωρίς γραμμές `────`, χωρίς περιττό `EXTRA_SUBJECT`, απόκρυψη ελλιπών πεδίων |
| **Εικόνα (PNG)** | Καθαρή, 100% offline κάρτα (`1080 px`) με διακριτικό λογότυπο στην αρχή και **exact προεπισκόπηση & επιβεβαίωση** πριν το share sheet | Μέσω `FileProvider` (`gr.meraproti.app.fileprovider`, [file_paths.xml](app/src/main/res/xml/file_paths.xml)) από `cacheDir/share/` με μοναδικό όνομα (`summary_*_<timestamp>_<nonce>.png`), ζωντανή ανανέωση με τα chips **«Όνομα»** / **«Σημειώσεις»**, εγγραφή μόνο στην επιβεβαίωση (χωρίς ορφανά αρχεία σε ακύρωση) και ξεχωριστή διατήρηση/εκκαθάριση |

Η οθόνη **Γράφημα** ανοίγει διάλογο **προεπισκόπησης & επιβεβαίωσης** που εμφανίζει την ίδια ακριβώς εικόνα με το τελικό PNG (χωρίς όνομα ή σημειώσεις, σταθερή φωτεινή παλέτα ανεξάρτητη από το νυχτερινό θέμα) πριν γραφτεί στο `cacheDir/share/chart_<type>_YYYY-MM-DD_<timestamp>_<nonce>.png` με ξεχωριστό καθαρισμό από τις κάρτες σύνοψης.

Η αντιγραφή κειμένου στο πρόχειρο επισημαίνεται ως ευαίσθητη (`EXTRA_IS_SENSITIVE` όπου υποστηρίζεται / compat extra) με **best-effort** αυτόματη εκκαθάριση σε 60″ (και στο reset) μόνο εφόσον το πρόχειρο περιέχει ακόμη το ίδιο κείμενο.

## Backup, Επαναφορά & Ιδιωτικότητα

| Μορφή | Τι περιλαμβάνει | Χρήση |
| --- | --- | --- |
| **`.xlsx` / `.csv`** | Ημερήσιες καταγραφές & διαστήματα ταΐσματος μόνο | Χειροκίνητη εξαγωγή/εισαγωγή (συμβατή με Google Sheets) |
| **`.zip`** | `history.xlsx`, `profile_settings.json` και προαιρετικά `baby_photo.jpg` | Χειροκίνητο πλήρες backup ή αυτόματο via SAF & WorkManager |

> **Σημείωση ιδιωτικότητας & διανομής:** Τα αντίγραφα `.zip` είναι **μη κρυπτογραφημένα (plaintext)** και περιέχουν ιστορικό, προφίλ, ρυθμίσεις και προαιρετικά φωτογραφία. Αν επιλέξετε φάκελο SAF που συγχρονίζεται σε cloud πάροχο (π.χ. Google Drive / Nextcloud), τα αρχεία ενδέχεται να ανέβουν εκτός συσκευής. Δείτε την πλήρη πολιτική απορρήτου στο [PRIVACY_POLICY.md](PRIVACY_POLICY.md).

- **Επιβεβαιωμένη καταγραφή, snapshot consistency & non-destructive εγγραφές**: η δημιουργία `.zip` είναι άμεση χωρίς κωδικούς· γίνεται transactional ανάγνωση DB με επανάληψη αν αλλάξουν δεδομένα ενδιάμεσα, upfront έλεγχος μεγέθους (φωτογραφία, ασυμπίεστο μέγεθος, `BoundedOutputStream`, `OpenableColumns.SIZE`), αποφυγή αντικατάστασης υπαρχόντων τοπικών αρχείων ή μη κενού SAF προορισμού, και το `lastBackupEpochMs` ενημερώνεται μόνο μετά από επιβεβαιωμένη, επαληθευμένη εγγραφή πλήρους `.zip` (με κοινό `Mutex` ανάμεσα σε manual backup, worker και reset).
- **Ασφαλής SAF εγγραφή & rotation (best-effort)**: εγγραφή σε `.tmp` → έλεγχος read-back → rename (με fallback επαληθευμένης αντιγραφής αν ο πάροχος SAF δεν υποστηρίζει rename), επαλήθευση τελικού ονόματος στη λίστα φακέλου, αναφορά αποτυχίας καθαρισμού temp/stale `.tmp` αρχείων, exponential backoff retry για παροδικά σφάλματα I/O (μόνιμο σφάλμα σε ανάκληση άδειας) και rotation έως **5** `meraproti_autobackup_*.zip` χωρίς διαγραφή χειροκίνητων/ξένων αρχείων· αν ο πάροχος SAF αρνηθεί διαγραφή, εμφανίζεται προειδοποίηση.
- **Μη καταστροφική επαναφορά & validation**: αυστηρό allowlist και απόρριψη διπλότυπων/άγνωστων ZIP entries, allowlist πεδίων JSON schema v1 (απόρριψη unknown keys), όριο βάθους JSON (`32`), αυστηρός έλεγχος `backupSchemaVersion`, εύρος έτους γέννησης (`2000..(τρέχον έτος + 1)`), απόρριψη raw control chars/ασύζευκτων surrogates & αυστηρή UTF-8 αποκωδικοποίηση, lossless apostrophe-safe CSV formula round-trip, JPEG magic bytes & ασφαλές decode πριν από αλλαγές, όρια πεδίων (όνομα `<= 80`, σημείωση `<= 500`, slots/ημέρα `<= 48`, βάρος `250 – 25.000 g`), διατήρηση `isOnboardingCompleted` από το backup, σαφής πολιτική για `metadata.profile == null` (`REPLACE_ALL`: διαγραφή τοπικού προφίλ μετά από commit / `MERGE_UPSERT`: διατήρηση), διατήρηση υπάρχουσας φωτογραφίας όταν `hasPhoto == false`, ατομικό `@Transaction` και exact rollback Room + DataStore + staged photo (και σε ακύρωση coroutine).
- **Reset (best-effort για εξωτερικά)**: διπλή επιβεβαίωση, εκτέλεση τοπικού reset πρώτα (DB, φωτογραφίες, `exports/`, `cacheDir/share/`, ρυθμίσεις/υπενθύμιση, matching clipboard) και προαιρετική διαγραφή εξωτερικών `meraproti_autobackup_*.zip` / `.tmp` (προεπιλογή: διατήρηση, με επαλήθευση re-list). Σε αποτυχία εξωτερικής διαγραφής διατηρείται η άδεια `treeUri` και προσφέρεται **«Επανάληψη διαγραφής»** πριν τη «Συνέχεια» (αποδέσμευση `releasePersistableUriPermission`). Αρχεία που εξήχθησαν ή κοινοποιήθηκαν εκτός εφαρμογής/φακέλου SAF δεν μπορούν να διαγραφούν από την εφαρμογή.
- **Αποκλεισμός Android backup**: `android:allowBackup="false"`, ρητή εξαίρεση `datastore/backup_settings.preferences_pb` στα [backup_rules.xml](app/src/main/res/xml/backup_rules.xml) και [data_extraction_rules.xml](app/src/main/res/xml/data_extraction_rules.xml), και εμφανής προειδοποίηση σε corruption του DataStore.

## Για Developers

**Stack:** Kotlin `2.5.0` (JDK 17) • AGP `9.5.3` • Gradle `9.9.4` • `compileSdk 37.1` (`targetSdk 36`) • Jetpack Compose (BOM `2026.12.00`, Material 3) • Room `2.8.5` (`v1→v5`) • DataStore `1.1.4` • WorkManager `2.12.0`.

> **Τοπικό Android SDK:** για το `compileSdk 37.1` (απαιτείται από `compose-bom:2026.12.00` / `androidx.core:1.19.0`) βεβαιωθείτε ότι είναι εγκατεστημένη η πλατφόρμα `platforms;android-37.1` (π.χ. `sdkmanager --install "platforms;android-37.1"`).

```bash
./gradlew testDebugUnitTest   # Unit tests
./gradlew lintDebug           # Android Lint report
./gradlew assembleDebug       # Debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleRelease     # Minified release APK (R8/resource shrinking)
./gradlew bundleRelease       # Minified release AAB για Google Play
```

- **CI ([build-apk.yml](.github/workflows/build-apk.yml))**: σε push/PR στο `main` τρέχει unit tests, compile `androidTest`, blocking `lintDebug`, παράγει `meraproti-debug-apk`, εκτελεί `connectedDebugAndroidTest` σε emulator και ανεβάζει το report (`if: always()`) για `app/build/reports/androidTests/connected/debug/` και `app/build/outputs/androidTest-results/connected/**/*.xml`.
- **Release ([release.yml](.github/workflows/release.yml))**: σε push tag `v*.*.*` εκτελεί πρώτα το gating job `connected-tests` (έλεγχος αντιστοίχισης tag–`versionName`, `testDebugUnitTest`, `compileDebugAndroidTestKotlin`, emulator `connectedDebugAndroidTest` και upload diagnostic report με `if: always()`). Μόνο εφόσον περάσουν τα instrumented tests τρέχει το `release` job (blocking `lintDebug` / `lintRelease`, υπογραφή & έλεγχος με `apksigner verify`, `SHA256SUMS.txt` χωρίς `--clobber` και δημοσίευση GitHub Release).
- **Google Play Store**: για διάθεση μέσω Google Play, η εφαρμογή χτίζεται ως υπογεγραμμένο Android App Bundle (`./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`) με το **ίδιο release keystore** ως upload key για το **Play App Signing**. Το [release.yml](.github/workflows/release.yml) ανεβάζει το ξεχωριστό workflow artifact `meraproti-release-aab` (`app-release.aab`, `SHA256SUMS.txt` και R8 `mapping.txt` για deobfuscation) χωρίς να το δημοσιεύει ως public APK asset στο GitHub Release. Η πολιτική απορρήτου για το Play Console βρίσκεται στο [PRIVACY_POLICY.md](PRIVACY_POLICY.md).

```bash
# Επαλήθευση ληφθέντος release APK & checksum (στον ίδιο φάκελο με τα assets)
sha256sum -c SHA256SUMS.txt
apksigner verify --verbose --print-certs app-release.apk
```
- **Ασφάλεια & Docs**: [PRIVACY_POLICY.md](PRIVACY_POLICY.md) (πολιτική απορρήτου Play Store) • [SECURITY.md](SECURITY.md) (πολιτική αναφοράς & actions pinning) • [`.github/dependabot.yml`](.github/dependabot.yml) • [CHANGELOG.md](CHANGELOG.md) • [docs/release.md](docs/release.md) • [docs/qa-checklist.md](docs/qa-checklist.md) • [docs/MIGRATION_AND_RELEASE.md](docs/MIGRATION_AND_RELEASE.md).

## Άδεια & Απόδοση (License & Attribution)

- **Κώδικας, UI strings & τεκμηρίωση**: **Apache License 2.0** (`Copyright © 2026 Sotiris Gkouzias`) — δείτε το [LICENSE](LICENSE).
- **Λογότυπο & brand assets** (`assets/logo.png`, `logo.webp`, `ic_launcher*`, `dayone_sun_badge.png`): `© 2026 Sotiris Gkouzias` — δεν καλύπτονται από την Apache 2.0 για εμπορική/παραπλανητική χρήση χωρίς άδεια.
- **Attribution**: κάθε αντιγραφή ή αναδιανομή απαιτεί αναφορά στον δημιουργό (**Sotiris Gkouzias**) και διατήρηση των ειδοποιήσεων πνευματικών δικαιωμάτων.
