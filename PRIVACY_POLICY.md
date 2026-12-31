# Πολιτική Απορρήτου — Μέρα Πρώτη (`gr.meraproti.app`)

**Τελευταία ενημέρωση:** 31 Δεκεμβρίου 2026 (`2026-12-31`)

Η εφαρμογή **«Μέρα Πρώτη»** (`gr.meraproti.app`) έχει σχεδιαστεί με αρχιτεκτονική **offline-first**, με προαιρετικό (opt-in) συγχρονισμό στο δικό σας Google Drive (SAF), και με απόλυτο σεβασμό στην ιδιωτικότητα των γονέων και των παιδιών τους. Δεν λειτουργεί με λογαριασμούς χρήστη, δεν επικοινωνεί με servers του δημιουργού ή τρίτων, και δεν περιλαμβάνει διαφημίσεις, εργαλεία ανάλυσης (analytics), trackers ή SDKs αναφοράς σφαλμάτων (crash reporting).

## 1. Συλλογή και αποθήκευση δεδομένων

- **Μηδενική αποστολή δεδομένων:** Η εφαρμογή δεν συλλέγει, δεν μεταδίδει και δεν αποθηκεύει προσωπικά δεδομένα σε διακομιστές του δημιουργού ή τρίτων.
- **Αποκλειστικά τοπική αποθήκευση:** Όλα τα δεδομένα που καταχωρείτε αποθηκεύονται αποκλειστικά στη συσκευή σας, στον ιδιωτικό αποθηκευτικό χώρο της εφαρμογής:
  - Ημερήσιες καταγραφές (θηλασμοί, συμπλήρωμα, πάνες, βάρος, ύψος/μήκος, σημειώσεις) και προφίλ νεογνού σε τοπική βάση δεδομένων **Room** (`dayone.db`).
  - Ρυθμίσεις εφαρμογής, αντιγράφων ασφαλείας και προαιρετικού συγχρονισμού σε **DataStore Preferences** (`backup_settings.preferences_pb`, `drive_sync_settings.preferences_pb`).
  - Προαιρετική φωτογραφία προφίλ (επιλέγεται από τον χρήστη μέσω του συστημικού Android Photo Picker / `PickVisualMedia`) στον ιδιωτικό φάκελο `baby_photos`.
- **Απενεργοποιημένο αυτόματο cloud backup του Android:** Το manifest ορίζει `android:allowBackup="false"`, ενώ οι κανόνες [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml) και [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml) εξαιρούν ρητά τη βάση δεδομένων, τις φωτογραφίες, τις εξαγωγές, το `datastore/backup_settings.preferences_pb`, το `datastore/drive_sync_settings.preferences_pb` και τα `sharedpref` από αυτόματο Android cloud backup και μεταφορά συσκευής.

## 2β. Προαιρετικός συγχρονισμός γονέων μέσω Google Drive (SAF)

- **Ενεργοποίηση μόνο κατ' επιλογή (default OFF):** Η εφαρμογή προσφέρει προαιρετικό συγχρονισμό ανά καταχώριση μέσω κοινόχρηστου αρχείου **`meraproti-sync.json`** που επιλέγει ο χρήστης μέσω του Android Storage Access Framework (SAF) στο δικό του Google Drive — χωρίς server και χωρίς λογαριασμό στην εφαρμογή.
- **Τι φεύγει από τη συσκευή:** Μόνο δομημένα δεδομένα φροντίδας (`infant`/ημερομηνία γέννησης, θηλασμοί, βάρος, ύψος σε `mm`, πάνες, σημειώσεις) με μεταδεδομένα συγχρονισμού (`UUID`, `revision`, `deviceId`, `deletedAt`). **Οι φωτογραφίες προφίλ εξαιρούνται** από τον συγχρονισμό (`v1.2.0`) και παραμένουν αποκλειστικά τοπικά (και στο ZIP backup).
- **Απλό κείμενο & αυστηρός διαχωρισμός:** Το `meraproti-sync.json` αποθηκεύεται ως **μη κρυπτογραφημένο απλό κείμενο (plaintext)** και είναι εντελώς ξεχωριστό από τα αυτόματα/χειροκίνητα backup `.zip`. Πρέπει να μοιράζεται μόνο με τον άλλο γονέα (με δικαίωμα επεξεργασίας).
- **Πριν την πρώτη συγχώνευση & απενεργοποίηση:** Πριν το πρώτο merge λαμβάνεται αυτόματα τοπικό αντίγραφο `.zip` στον ιδιωτικό φάκελο `filesDir/exports/`. Η απενεργοποίηση του συγχρονισμού ή το reset της εφαρμογής **δεν** τροποποιεί και **δεν** διαγράφει το αρχείο στο Google Drive.

## 2. Αντίγραφα ασφαλείας (Backups), SAF και εξαγωγές

- Η εφαρμογή επιτρέπει χειροκίνητη εξαγωγή αρχείων (`.xlsx`, `.csv`) καθώς και χειροκίνητα ή προαιρετικά προγραμματισμένα αυτόματα πλήρη αντίγραφα ασφαλείας **`.zip`** μέσω του **Storage Access Framework (SAF)** και **WorkManager**. Όλες οι εξαγωγές και τα τοπικά/SAF αντίγραφα ασφαλείας εκτελούνται **μόνο κατόπιν επιλογής/ενέργειας του χρήστη** (τα αυτόματα αντίγραφα είναι απενεργοποιημένα εκ προοιμίου και ενεργοποιούνται μόνο εφόσον ο χρήστης επιλέξει ρητά φάκελο SAF και συχνότητα).
- Κάθε αρχείο `.zip` περιέχει `history.xlsx`, `profile_settings.json` και (προαιρετικά) `baby_photo.jpg`.
- Τα αντίγραφα ασφαλείας `.zip`, `.xlsx` και `.csv` αποθηκεύονται **μη κρυπτογραφημένα (plaintext)** στον φάκελο ή προορισμό που επιλέγει ο ίδιος ο χρήστης.
- **Επιλογή cloud παρόχου από τον χρήστη:** Εάν επιλέξετε μέσω SAF φάκελο που συγχρονίζεται με δικό σας πάροχο cloud (π.χ. Google Drive, Nextcloud ή άλλον πάροχο αποθήκευσης), τα αντίγραφα ασφαλείας ενδέχεται να ανέβουν εκτός συσκευής βάσει της πολιτικής απορρήτου του παρόχου που επιλέξατε. Η μεταφόρτωση και αποθήκευση πραγματοποιείται αποκλειστικά από το σύστημα/πάροχο του χρήστη και όχι από διακομιστές της εφαρμογής· ο δημιουργός της εφαρμογής δεν έχει καμία πρόσβαση σε αυτά τα αρχεία.

## 3. Κοινοποίηση συνόψεων, γραφημάτων και πρόχειρο

- Η κοινοποίηση εξαγόμενων αρχείων, συνόψεων (κείμενο ή εικόνα PNG) και γραφημάτων (εικόνα PNG) πραγματοποιείται **μόνο κατόπιν ρητής επιλογής/ενέργειας και επιβεβαίωσης** από τον χρήστη.
- Για την ασφαλή κοινοποίηση αρχείων χρησιμοποιείται ιδιωτικός `FileProvider` (`gr.meraproti.app.fileprovider`, `android:exported="false"`, `android:grantUriPermissions="true"`), αυστηρά περιορισμένος στους φακέλους `filesDir/exports/` και `cacheDir/share/` ([`file_paths.xml`](app/src/main/res/xml/file_paths.xml)).
- Στις κάρτες σύνοψης (κείμενο, αντιγραφή και PNG) παρέχεται επιλογή **εξαίρεσης ονόματος και σημειώσεων** πριν από την κοινοποίηση. Τα γραφήματα PNG δεν περιλαμβάνουν όνομα ή σημειώσεις.
- Το κείμενο που αντιγράφεται στο πρόχειρο επισημαίνεται ως ευαίσθητο (`EXTRA_IS_SENSITIVE` όπου υποστηρίζεται) και εκκαθαρίζεται με best-effort προσπάθεια έπειτα από 60 δευτερόλεπτα (ή κατά τη διαγραφή όλων των δεδομένων), εφόσον δεν έχει αντικατασταθεί από άλλο περιεχόμενο.

## 4. Δικαιώματα Android (`AndroidManifest.xml`)

- Το [`app/src/main/AndroidManifest.xml`](app/src/main/AndroidManifest.xml) της εφαρμογής **δεν δηλώνει κανένα δικαίωμα χρήστη** — δεν ζητείται `INTERNET`, `POST_NOTIFICATIONS`, κάμερα, τοποθεσία, επαφές ή ευρεία πρόσβαση στον αποθηκευτικό χώρο.
- Στο τελικό συγχωνευμένο manifest (merged release manifest) προστίθενται αυτόματα από τις βιβλιοθήκες **AndroidX WorkManager / Core** μόνο τα εξής τυπικά δικαιώματα συστήματος για τον τοπικό προγραμματισμό των προαιρετικών αυτόματων αντιγράφων SAF:
  - `android.permission.WAKE_LOCK`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.RECEIVE_BOOT_COMPLETED`
  - `android.permission.FOREGROUND_SERVICE`
  - `gr.meraproti.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (`protectionLevel="signature"`)
- Επειδή **απουσιάζει πλήρως το δικαίωμα `INTERNET`**, η εφαρμογή δεν μπορεί τεχνικά να πραγματοποιήσει καμία δικτυακή σύνδεση ή αποστολή δεδομένων.

## 5. Διαγραφή δεδομένων

Μπορείτε να διαγράψετε πλήρως τα δεδομένα σας ανά πάσα στιγμή με τους εξής τρόπους:

1. **Μέσα από την εφαρμογή:** **«Διαχείριση Δεδομένων»** (από την αρχική οθόνη, το top bar του ημερολογίου ή το **Προφίλ**) → **«Διαγραφή όλων»** (με διπλή επιβεβαίωση). Η ενέργεια διαγράφει τη βάση δεδομένων Room, τη φωτογραφία προφίλ, τα τοπικά `exports/`, το `cacheDir/share/`, τις ρυθμίσεις/υπενθυμίσεις, τυχόν ταυτιζόμενο κείμενο στο πρόχειρο και — προαιρετικά, αν το επιλέξετε — τα εξωτερικά `meraproti_autobackup_*.zip` στον επιλεγμένο φάκελο SAF.
2. **Από τις ρυθμίσεις Android:** Εκκαθάριση αποθηκευτικού χώρου εφαρμογής ή **απεγκατάσταση** της εφαρμογής.

Σημείωση: Αρχεία που έχετε ήδη εξάγει εκτός του φακέλου εφαρμογής ή κοινοποιήσει σε εφαρμογές τρίτων (π.χ. Viber, Messenger, email, cloud drive) δεν ελέγχονται από την εφαρμογή και πρέπει να διαγραφούν απευθείας από εσάς.

## 6. Ιδιωτικότητα παιδιών

Η εφαρμογή προορίζεται για χρήση από γονείς και φροντιστές για την προσωπική καταγραφή της καθημερινής φροντίδας του νεογνού τους. Επειδή όλα τα δεδομένα παραμένουν αποκλειστικά στη συσκευή του χρήστη, **δεν συλλέγονται, δεν αποθηκεύονται εκτός συσκευής και δεν κοινοποιούνται** προσωπικά δεδομένα παιδιών ή γονέων προς τον δημιουργό ή τρίτους.

## 7. Αλλαγές στην πολιτική & Επικοινωνία

Ενδεχόμενες μελλοντικές αλλαγές στην παρούσα πολιτική θα δημοσιεύονται στο παρόν αρχείο με ενημερωμένη ημερομηνία στην κορυφή.

- **Δημιουργός:** Sotiris Gkouzias
- **Email επικοινωνίας:** `sotiris.gkouzias@gmail.com`
- **GitHub Issues (γενικές ερωτήσεις / σφάλματα):** <https://github.com/sgkouzias/MeraProti/issues>
- **Αναφορές ασφαλείας:** Δείτε το [`SECURITY.md`](SECURITY.md) (χρήση GitHub Security Advisories, όχι δημόσιο issue).

---

## English Summary (for Google Play Console Review)

**Last updated:** December 31, 2026 (`2026-12-31`)

- **Offline-first with optional user-owned Google Drive SAF sync:** **Mera Proti** (`gr.meraproti.app`) operates offline-first with no developer or third-party servers, no user accounts, and no ads, analytics, trackers, or crash-reporting SDKs. Users may optionally enable (opt-in, default OFF) record-level sync via a shared plaintext file (`meraproti-sync.json`) chosen through Android SAF in their own Google Drive; profile photos are excluded from sync, and disabling sync or resetting the app never modifies or deletes the Drive file.
- **Local-only storage:** All logs, notes, settings, and the optional profile photo (selected via Android Photo Picker / `PickVisualMedia`) are stored exclusively on the user's device in a local **Room** database (`dayone.db`), **DataStore Preferences** (`backup_settings.preferences_pb`, `drive_sync_settings.preferences_pb`), and private app storage (`baby_photos`). Android automatic backup is disabled (`android:allowBackup="false"` with explicit rules in `backup_rules.xml` and `data_extraction_rules.xml`).
- **Backups & sharing:** Manual exports (`.xlsx`, `.csv`) and manual or optional scheduled backups (`.zip` via SAF and WorkManager, disabled by default) run strictly upon user choice/action and produce **plaintext (unencrypted)** files saved only where the user chooses. If the user selects a SAF folder synced to their own cloud provider (e.g., Google Drive), any upload/storage is performed by the user's system/provider — not by app servers — and is governed by that provider's privacy policy. Sharing exports, summaries (text/PNG), and charts (PNG) uses a non-exported `FileProvider` (`gr.meraproti.app.fileprovider`, `filesDir/exports/` and `cacheDir/share/`), only after explicit user action/confirmation, with optional exclusion of baby name and notes. Clipboard copies are marked sensitive (`EXTRA_IS_SENSITIVE`) with best-effort auto-clearing after 60 seconds.
- **Permissions:** The app manifest declares **no user permissions** (no `INTERNET`, `POST_NOTIFICATIONS`, camera, location, or broad storage access). The merged release manifest only includes standard AndroidX WorkManager/Core permissions (`WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, and signature-level `gr.meraproti.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`) for local scheduling of optional SAF backups. Without `INTERNET`, no network requests can occur.
- **Data deletion:** Users can permanently delete all local data (and optionally external `meraproti_autobackup_*.zip` files in the selected SAF folder) via **Data Management («Διαχείριση Δεδομένων»)** — reachable from Welcome, the Calendar top bar, or Profile — → **"Διαγραφή όλων"** (double confirmation), or by clearing app storage / uninstalling the app. Files already exported or shared externally must be deleted by the user.
- **Children's privacy & contact:** Intended for parents and caregivers; no personal data of children or parents leaves the device. Contact **Sotiris Gkouzias** via `sotiris.gkouzias@gmail.com` or <https://github.com/sgkouzias/MeraProti/issues> (security reports via [`SECURITY.md`](SECURITY.md)).
