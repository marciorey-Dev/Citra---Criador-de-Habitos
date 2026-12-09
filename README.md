# 🍊 Citra

**Citra** is an offline-first productivity, organization, and personal finance Android application built with **Kotlin** and **Jetpack Compose (Material 3)**. Combining a warm, citrus-inspired design with fast local persistence (**Room Database + WorkManager**), Citra unifies a customizable Pomodoro focus timer, tasks and habit tracking, interactive calendar sync, an Obsidian-style Markdown & LaTeX notes workspace, multi-format document readers, personal finance tools, and adaptive home screen widgets.

---

## 🌟 Key Features

### ⏱️ Arancia Focus Timer & Distraction Guard
* **Customizable Cycles:** Flexible focus intervals paired with configurable breaks and category tagging.
* **Persistent Background Timer:** Foreground service (`TimerForegroundService`) and alarm coordination keep countdowns accurate even when the app is backgrounded or restarted.
* **Ambient Audio & Alerts:** Supports local music playback during focus/breaks alongside customizable notification and exact alarm behavior (`SCHEDULE_EXACT_ALARM`).
* **Distraction Blocker:** Optional accessibility/overlay focus guard (`FocusDistractionService`) to help minimize interruptions during active sessions.

### 📋 Tasks, Habits & Interactive Calendar
* **Priority Tasks & "Won't Do" Tracking:** Create tasks with due dates, reminders, priority levels (`Alta`, `Média`, `Baixa`), checklists, and categories. Struck-out items (completed or marked as won't do) preserve completion/dismissal timestamps with the most recently struck-out items shown first.
* **Habit Variants & Streaks:** Supports standard daily/weekly completion habits, quantitative targets, and streak history with automated habit journal note integration.
* **Calendar & System Sync:** Unified date view uniting tasks, habits, notes, and device calendar events via Android's `CalendarContract` (`CalendarSyncWorker`).
* **Alarm Watchdog:** Boot recovery (`BootReceiver`) and periodic health checks (`AlarmWatchdogWorker`) ensure scheduled reminders survive device reboots.

### 📝 Obsidian-Style Notes & Multi-Format Document Readers
* **Rich Markdown & LaTeX:** Visual Markdown editor/viewer (`ObsidianMarkdownEngine`) featuring headings, checklists, tables, callouts, toggles, inline math (`LatexFormulaRenderer`), native syntax highlighting (`CodeHighlighter`), inline image/audio attachments, and `[[WikiLinks]]`.
* **External Document Readers:** Built-in readers for **PDF**, **DOCX** (read & edit), **EPUB**, **MOBI**, **CBZ**, and **FB2** with high-resolution crisp rendering, smooth zoomed panning, outline/page quick navigation, and conversion into native Citra notes.
* **Citra Docs Folder & Safe Trash:** Automatic `.md` file organization (`CitraDocsFileManager`), full version history, export support (`.md`, `.pdf`, `.txt`, `.html`), and a 30-day recovery trash bin whose empty action immediately hides trashed notes in the UI while safely purging files and database rows in the background (`EmptyTrashWorker`).

### 💰 Personal Finances
* **Transactions & Categories:** Track income and expenses with quick calculator entry, filters, and category summaries.
* **Goal Wallets & Tools:** Manage savings wallets, recurring items, linked financial Markdown report notes, and optional privacy lock protection.

### 🧩 Home Screen Widgets (Light & Dark Theme)
All Citra widgets automatically adapt to the device's system Light and Dark themes:
* **Tasks Widget (`CitraTasksWidgetProvider`):** Monitors pending tasks sorted by due date and priority with one-tap check-off.
* **Habits Widget (`CitraHabitsWidgetProvider`):** Quick daily habit monitoring and check-in.
* **Timer Widget (`CitraTimerWidgetProvider`):** Live focus timer status and controls.
* **Pinned Note & Notes List Widgets (`CitraNotePreviewWidgetProvider`, `CitraNotesListWidgetProvider`):** Fast access to recent or pinned notes directly from the home screen.

---

## 🛠️ Tech Stack & Architecture

* **Language & UI:** Kotlin + Jetpack Compose (Material Design 3)
* **Local Persistence:** Room Database (schema migrations + DAOs) + SharedPreferences
* **Background Work:** Android WorkManager, Foreground Services, BroadcastReceivers, and AppWidgets
* **Documents & Graphics:** Android `PdfRenderer`, `pdfbox-android`, custom DOCX / EPUB / MOBI / CBZ / FB2 engines, Coil
* **Target SDK:** Android `minSdk 24`, `targetSdk 36`, `compileSdk 36.1`

---

## 📂 Data, Backup & Privacy

* **100% Local-First Architecture:** All tasks, habits, notes, finances, focus sessions, and achievements are stored locally on the device without requiring any cloud account.
* **Backups & Auto-Storage:** Full `.json` export/import (`BackupManager`) and scheduled local folder backups (`AutoDeviceStorageManager`).

---

## 🚀 Building the APK via GitHub Actions

This repository includes an automated CI workflow in [`.github/workflows/android-apk-ci.yml`](.github/workflows/android-apk-ci.yml) (see [`WORKFLOW_ACTIONS.md`](WORKFLOW_ACTIONS.md) for full instructions).

### Quick Steps:
1. **Automatic Builds:** Every `push` or `pull_request` triggers **Citra Android APK Workflow**.
2. **Manual Trigger:**
   - Open the **Actions** tab in your GitHub repository.
   - Select **Citra Android APK Workflow** and click **Run workflow**.
   - Choose `debug` or `release` and confirm.
3. **Download:** Grab the **Citra-APK-debug** or **Citra-APK-release** artifact once the workflow completes.

---

## 👤 Author & Credits

* **Developer:** Márcio Rey
* **Email:** marcioreyakm@gmail.com
* **WhatsApp:** +244 932 918 030

---

*Copyright © Márcio Rey. All rights reserved.*
