<p align="center">
  <img src="assets/logo.png" alt="Λογότυπο Μέρα Πρώτη" width="112" />
</p>

# Μέρα Πρώτη

Offline-first εφαρμογή Android στα Ελληνικά για την καθημερινή παρακολούθηση νεογνού από την πρώτη ημέρα (`gr.meraproti.app`): θηλασμοί, συμπλήρωμα, πάνες, βάρος, γραφήματα και κοινοποιήσιμες συνόψεις.

**Android 8.0+ (API 26–36)** • **100% Offline** (χωρίς `INTERNET` / `POST_NOTIFICATIONS`) • **Ελληνικά** • **Kotlin & Jetpack Compose** • **Apache 2.0**

## Τι κάνει

- **Μηνιαίο ημερολόγιο**: επισήμανση ημέρας γέννησης («Μέρα 1η»), ημερήσιοι δείκτες, δυναμικό chip «Σήμερα» και πολλαπλή επιλογή ημερών.
- **Ημερήσια καταγραφή**: διαστήματα ταΐσματος (`BREAST`, `SUPPLEMENT`, `MIXED`) με σημειώσεις, αυτόματο άθροισμα `ml` & `ml/θηλ.`, πάνες και βάρος με carry-forward / `Δ`.
- **Γραφήματα χρονοσειρών**: διαδραστική προβολή για θηλασμούς, βάρος, συμπλήρωμα, `ml/θηλ.`, ουρήσεις και κενώσεις (`7 / 14 / 30 ημ.`, `Μήνας`).
- **Προφίλ & υπενθυμίσεις**: στοιχεία νεογνού με τοπική φωτογραφία, ειδοποιήσεις νέων ρεκόρ και προαιρετικές υπενθυμίσεις backup **μόνο εντός εφαρμογής** (`7 / 14 / 30 ημ.`).
- **Θέμα & προσβασιμότητα**: φωτεινό & νυχτερινό θέμα (WCAG AA), ελληνική τυπογραφία με `tnum` αριθμούς, κίνηση και απτική ανάδραση.

## Κοινοποίηση

Και οι τρεις συνόψεις (**Ημέρας**, **Μήνα**, **Επιλεγμένων ημερών**) προσφέρουν κοινό διάλογο επιλογής:

| Μορφή | Περιγραφή | Λεπτομέρειες |
| --- | --- | --- |
| **Κείμενο (Compact)** | Φιλικό για στενά chat bubbles (Viber / Messenger) | Χωρίς γραμμές `────`, χωρίς περιττό `EXTRA_SUBJECT`, απόκρυψη ελλιπών πεδίων |
| **Εικόνα (PNG)** | Καθαρή, 100% offline κάρτα (`1080 px`) με διακριτικό λογότυπο στην αρχή | Μέσω `FileProvider` (`gr.meraproti.app.fileprovider`, [file_paths.xml](app/src/main/res/xml/file_paths.xml)) από `cacheDir/share/` (`summary_day_*.png`, `summary_month_*.png`, `summary_selected_*.png`) με καθαρισμό παλιών `*.png` |

Η οθόνη **Γράφημα** υποστηρίζει επίσης κοινοποίηση του επιλεγμένου γραφήματος ως κάρτα **PNG** υψηλής αντίθεσης (σταθερή φωτεινή παλέτα, ανεξάρτητη από το νυχτερινό θέμα) στο `cacheDir/share/chart_<type>_YYYY-MM-DD.png` μέσω του ίδιου `FileProvider` pipeline.

## Backup, Επαναφορά & Ιδιωτικότητα

| Μορφή | Τι περιλαμβάνει | Χρήση |
| --- | --- | --- |
| **`.xlsx` / `.csv`** | Ημερήσιες καταγραφές & διαστήματα ταΐσματος μόνο | Χειροκίνητη εξαγωγή/εισαγωγή (συμβατή με Google Sheets) |
| **`.zip`** | `history.xlsx`, `profile_settings.json` και προαιρετικά `baby_photo.jpg` | Χειροκίνητο πλήρες backup ή αυτόματο via SAF & WorkManager |

> **Σημείωση ιδιωτικότητας:** Τα αντίγραφα `.zip` είναι **μη κρυπτογραφημένα (plaintext)** και περιέχουν ιστορικό, προφίλ, ρυθμίσεις και προαιρετικά φωτογραφία. Αν επιλέξετε φάκελο SAF που συγχρονίζεται σε cloud πάροχο (π.χ. Google Drive / Nextcloud), τα αρχεία ενδέχεται να ανέβουν εκτός συσκευής.

- **Επιβεβαιωμένη καταγραφή & σειριοποίηση**: η δημιουργία `.zip` είναι άμεση χωρίς κωδικούς· το `lastBackupEpochMs` ενημερώνεται μόνο μετά από επιβεβαιωμένη, επαληθευμένη εγγραφή πλήρους `.zip` (με `Mutex` ανάμεσα σε manual backup και worker).
- **Ασφαλής SAF εγγραφή & rotation**: εγγραφή σε `.tmp` → έλεγχος read-back → rename, exponential backoff retry για παροδικά σφάλματα I/O (μόνιμο σφάλμα σε ανάκληση άδειας) και rotation έως **5** `meraproti_autobackup_*.zip` χωρίς διαγραφή χειροκίνητων/ξένων αρχείων.
- **Μη καταστροφική επαναφορά**: staging & cross-validation όλων των αρχείων πριν από αλλαγή σε DB/φωτογραφία/DataStore, διατήρηση υπάρχουσας φωτογραφίας όταν `hasPhoto == false`, ατομικό `@Transaction` και rollback σε αποτυχία.
- **Ασφαλές reset**: διπλή επιβεβαίωση, ανάκληση SAF permission (`releasePersistableUriPermission`), καθαρισμός ρυθμίσεων/υπενθύμισης και προαιρετική διαγραφή εξωτερικών `meraproti_autobackup_*.zip` (προεπιλογή: διατήρηση).
- **Αποκλεισμός Android backup**: `android:allowBackup="false"`, ρητή εξαίρεση `datastore/backup_settings.preferences_pb` στα [backup_rules.xml](app/src/main/res/xml/backup_rules.xml) και [data_extraction_rules.xml](app/src/main/res/xml/data_extraction_rules.xml), και εμφανής προειδοποίηση σε corruption του DataStore.

## Για Developers

**Stack:** Kotlin `2.3.20` (JDK 17) • AGP `9.0.1` • Gradle `9.1.0` • Jetpack Compose (BOM `2026.03.01`, Material 3) • Room `2.8.4` (`v1→v5`) • DataStore `1.1.4` • WorkManager `2.10.0`.

```bash
./gradlew testDebugUnitTest   # Unit tests
./gradlew lintDebug           # Android Lint report
./gradlew assembleDebug       # Debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleRelease     # Minified release APK (R8/resource shrinking)
```

- **CI ([build-apk.yml](.github/workflows/build-apk.yml))**: σε push/PR στο `main` τρέχει unit tests, compile `androidTest`, blocking `lintDebug`, παράγει `meraproti-debug-apk` και εκτελεί `connectedDebugAndroidTest` σε emulator.
- **Release ([release.yml](.github/workflows/release.yml))**: σε push tag `v*.*.*` τρέχει tests + blocking `lintDebug` / `lintRelease`, υπογράφει & επαληθεύει το `release` APK (`apksigner verify`) και δημοσιεύει GitHub Release.
- **Οδηγοί & Release docs**: [CHANGELOG.md](CHANGELOG.md) • [docs/release.md](docs/release.md) (keystore & tags) • [docs/qa-checklist.md](docs/qa-checklist.md) • [docs/MIGRATION_AND_RELEASE.md](docs/MIGRATION_AND_RELEASE.md).

## Άδεια & Απόδοση (License & Attribution)

- **Κώδικας, UI strings & τεκμηρίωση**: **Apache License 2.0** (`Copyright © 2026 Sotiris Gkouzias`) — δείτε το [LICENSE](LICENSE).
- **Λογότυπο & brand assets** (`assets/logo.png`, `logo.webp`, `ic_launcher*`, `dayone_sun_badge.png`): `© 2026 Sotiris Gkouzias` — δεν καλύπτονται από την Apache 2.0 για εμπορική/παραπλανητική χρήση χωρίς άδεια.
- **Attribution**: κάθε αντιγραφή ή αναδιανομή απαιτεί αναφορά στον δημιουργό (**Sotiris Gkouzias**) και διατήρηση των ειδοποιήσεων πνευματικών δικαιωμάτων.
