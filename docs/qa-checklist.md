# Release-Candidate QA Checklist (`gr.meraproti.app`)

Εκτελέστε πριν από κάθε release tag `v*.*.*` σε πραγματική συσκευή (και/ή emulator για migrations/permissions).

## Εγκατάσταση, Άδειες & Migrations
- [ ] **Fresh install**: καθαρή εγκατάσταση ανοίγει το onboarding (`BabyProfileScreen`) χωρίς crashes· το `AndroidManifest.xml` / merged manifest δεν περιέχει `INTERNET` ή `POST_NOTIFICATIONS`.
- [ ] **Room upgrade (in-place)**: αναβάθμιση από παλαιότερο build με ίδιο `applicationId` και ίδιο κλειδί διατηρεί εγγραφές, ταΐσματα, προφίλ και φωτογραφία (`v1→v5`).
- [ ] **Migration από παλιό `applicationId` (`com.dayone.app`)**: εξαγωγή `.xlsx`/`.csv` από την παλιά εφαρμογή → εισαγωγή με προεπισκόπηση στη `gr.meraproti.app` (`Merge/Upsert` και `Replace All`) → επαλήθευση ημερών, ταϊσμάτων και βάρους.

## Plaintext Backup, Reset & Restore
- [ ] **Full `.zip` export → Reset (προεπιλογή: διατήρηση εξωτερικών `.zip`) → Restore**:
  - [ ] Το `.zip` αποθηκεύεται άμεσα χωρίς κωδικούς και εμφανίζεται σαφής ειδοποίηση plaintext.
  - [ ] Στον διάλογο reset προτείνεται πρώτα πλήρες `.zip` backup και το checkbox διαγραφής εξωτερικών `meraproti_autobackup_*.zip` είναι **unchecked** από προεπιλογή.
  - [ ] Μετά το reset: βάση, προφίλ, τοπική φωτογραφία, `exports/` και `cacheDir/share/` είναι άδεια, η άδεια SAF έχει αποδεσμευτεί και **δεν** εμφανίζεται άμεσα reminder στην άδεια εφαρμογή.
  - [ ] Τα εξωτερικά `meraproti_autobackup_*.zip` διατηρήθηκαν και επαναφέρουν πλήρως ιστορικό, προφίλ, ρυθμίσεις και φωτογραφία.
- [ ] **Reset με opt-in διαγραφή εξωτερικών**: με checked το checkbox, διαγράφονται μόνο τα `meraproti_autobackup_*.zip` (όχι χειροκίνητα `meraproti_backup_*.zip` ή ξένα `.zip`).
- [ ] **Restore με `hasPhoto == false`**: εισαγωγή `.zip` χωρίς φωτογραφία **διατηρεί** την υπάρχουσα τοπική φωτογραφία προφίλ.
- [ ] **Restore με ελλιπή / κενή / κατεστραμμένη φωτογραφία**: επιστρέφεται σαφές σφάλμα χωρίς να χαθούν προηγούμενες εγγραφές, προφίλ, φωτογραφία ή ρυθμίσεις DataStore.
- [ ] **Επιβεβαιωμένο `lastBackupEpochMs`**: εξαγωγή `.xlsx`/`.csv`, share-sheet `.zip` ή ακύρωση του Save dialog **δεν** ενημερώνουν το «Τελευταίο backup»· το κουμπί της υπενθύμισης ανοίγει αποθήκευση πλήρους `.zip`.

## SAF Auto-Backup & Rotation
- [ ] **Ειδοποίηση cloud SAF**: η κάρτα αυτοματισμού αναφέρει ξεκάθαρα ότι φάκελος συγχρονισμού cloud μπορεί να ανεβάσει plaintext `.zip` εκτός συσκευής.
- [ ] **Ανάκληση άδειας SAF**: ανάκληση πρόσβασης φακέλου από ρυθμίσεις συσκευής εμφανίζει σαφές μόνιμο σφάλμα (χωρίς crash ή ατέρμονο retry).
- [ ] **Rotation με χειροκίνητα `.zip`**: με >5 `meraproti_autobackup_*.zip`, χειροκίνητα `meraproti_backup_*.zip` και ξένα `.zip` στον ίδιο φάκελο, διαγράφονται μόνο τα παλαιότερα `meraproti_autobackup_*.zip` (διατηρούνται τα 5 πιο πρόσφατα).

## Κοινοποίηση (Κείμενο & Εικόνα PNG)
- [ ] **Σύνοψη Ημέρας**: επιλογή **Κείμενο** (compact χωρίς `────`, χωρίς περιττό `EXTRA_SUBJECT`) και **Εικόνα** (PNG `summary_day_*.png` με διακριτικό λογότυπο στην αρχή) σε **Viber** και **Messenger**.
- [ ] **Σύνοψη Μήνα**: επιλογή **Κείμενο** και **Εικόνα** (`summary_month_*.png`) σε **Viber** και **Messenger**.
- [ ] **Σύνοψη Επιλεγμένων**: επιλογή **Κείμενο** και **Εικόνα** (`summary_selected_*.png`) με συνεχόμενες, μη συνεχόμενες και cross-year ημερομηνίες σε **Viber** και **Messenger**.
- [ ] **Offline & καθαρισμός cache**: το PNG δημιουργείται και ανοίγει με Airplane Mode ενεργό· παλιά προσωρινά `*.png` στον φάκελο `cacheDir/share/` καθαρίζονται πριν το νέο render.

## UI, Προσβασιμότητα & Lifecycle
- [ ] **Dark theme**: επαρκής αντίθεση και ευαναγνωσιμότητα σε όλες τις οθόνες, dialogs και κάρτες (ημερολόγιο, καταγραφή, γράφημα, backup/sync, προφίλ).
- [ ] **Μεγάλο font scale (1.3x–2.0x)**: καμία κοπή κειμένου ή overlap σε top bars, chips, legends γραφήματος, κάρτες σύνοψης και dialogs.
- [ ] **TalkBack**: λογική σειρά εστίασης και σαφείς περιγραφές (`contentDescription`) στα εικονίδια, κουμπιά αποθήκευσης/κοινοποίησης και dialog επιλογών.
- [ ] **Rotation & Process Death**: εναλλαγή portrait/landscape και επιστροφή μετά από background kill («Don't keep activities» / `adb shell am kill gr.meraproti.app`) διατηρούν αποθηκευμένα δεδομένα και δεν προκαλούν crash.
