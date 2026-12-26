# DocFrame — Offline Chat Document Photo Gallery

[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9336)-1B2A4A?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Privacy](https://img.shields.io/badge/Privacy-100%25%20Offline%20%7C%20No%20Internet%20Permission-1E6A63)](#privacy--permissions)
[![Release](https://img.shields.io/badge/Download-APK%20v1.1.0%20(1.6%20MB)-B5721A)](https://github.com/Harsh-1196/docframe/releases/latest)

**DocFrame** is a 100% offline, Play Store–safe Android 16 (API 36) gallery app that automatically surfaces full-resolution images sent as **Documents** in WhatsApp and WhatsApp Business and saves them straight into your phone's main Gallery (`Pictures/DocPhotoGallery`)—zero manual digging, zero duplicates, and zero cloud uploads.

> **Download:** Grab the R8-optimized release APK (1.6 MB) from the [Latest GitHub Release](https://github.com/Harsh-1196/docframe/releases/latest) (`DocFrame-release.apk`).

---

## Key Highlights

- **100% Offline & Privacy-First:** Does **not** declare the `INTERNET` permission. Zero servers, zero analytics, zero tracking.
- **Play Store–Safe Storage Access:** Never requests `MANAGE_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES`. Uses Android's Storage Access Framework (SAF) read-only permissions and `MediaStore` write APIs exclusively.
- **Zero-Friction Background Modes:**
  - **Auto-Save in Background:** Quietly copies new document photos straight into `Pictures/DocPhotoGallery` via `WorkManager` (respecting battery and low-storage constraints).
  - **Quick Save Silent Notification:** Posts a silent alert (*"X new document photos found"*) with a one-tap **Save All** action button—saves in the background without opening the app.
  - **Manual Only:** Browse and save on demand.
- **Built for 1,000+ Uncompressed Photos (60/120fps Scrolling):**
  - Instant cold start (~588 ms R8 release) from a local **Room** metadata cache, followed by a background diff scan.
  - Direct `DocumentsContract.buildChildDocumentsUriUsingTree()` 6-column cursor queries (bans slow `DocumentFile` traversal).
  - 3-tier **Coil 3** thumbnail pipeline: instant disk-cache lookup → embedded JPEG EXIF thumbnail (~2–4 ms) → in-process downsampled `ImageDecoder`/`BitmapFactory` → SAF provider fallback with `CancellationSignal`, throttled to 3 parallel decodes.
  - GPU `Bitmap.Config.HARDWARE` promotion with async disk-cache persistence (30% RAM cache / 300 MB disk cache), zero scrolling crossfade overdraw, proactive lookahead prefetching (24 ahead / 9 behind), and instant thumbnail placeholders in the full-screen viewer.
- **Atomic Exports & Zero Duplicates:** Uses `MediaStore` `IS_PENDING = 1 -> 0` (API 29+) and atomic temp-file rename (API 24–28) so interrupted saves never leave 0-byte ghost files, while Room tracks exported `(documentId, lastModified)` pairs.
- **Built-in Demo Mode:** Includes 6 procedurally generated on-device sample photos so anyone (including Play Store reviewers) can test every screen and export flow immediately.

---

## Screenshots at a Glance

| Onboarding | OEM Folder Guide | Background Sync Modes |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01-onboarding-connect.png" width="230" alt="Onboarding Step 1" /> | <img src="docs/screenshots/02-oem-folder-guide.png" width="230" alt="OEM Folder Picker Guide" /> | <img src="docs/screenshots/03-onboarding-sync-modes.png" width="230" alt="Background Sync Modes" /> |

| Gallery Grid | Multi-Select Mode | Full-Screen Viewer |
| :---: | :---: | :---: |
| <img src="docs/screenshots/04-gallery-grid.png" width="230" alt="Gallery Grid" /> | <img src="docs/screenshots/05-gallery-multiselect.png" width="230" alt="Multi-Select Mode" /> | <img src="docs/screenshots/06-photo-viewer.png" width="230" alt="Full-Screen Photo Viewer" /> |

| Saved to Gallery | Settings | In-App Privacy Policy |
| :---: | :---: | :---: |
| <img src="docs/screenshots/07-gallery-saved.png" width="230" alt="Saved Gallery Confirmation" /> | <img src="docs/screenshots/08-settings.png" width="230" alt="Settings" /> | <img src="docs/screenshots/09-privacy-policy.png" width="230" alt="Privacy Policy" /> |

---

## Step-by-Step Tutorial: How to Use DocFrame

### Step 1: Connect Your Documents Folder (or Try Sample Photos)

When you open DocFrame for the first time, you'll see a 2-step setup screen:

1. Tap **Connect** next to **WhatsApp Documents** and/or **WhatsApp Business Documents**.
2. Android's native folder picker opens pre-pointed to the exact Documents directory:
   - **WhatsApp:** `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents`
   - **WhatsApp Business:** `Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Documents`
3. Tap **Use this folder** → **Allow** to grant persistent **read-only** access.
4. **OEM Picker Tip:** If your phone's file picker opens at the root directory instead of jumping directly to the folder, tap the **`?`** help icon next to **Connect** to view the numbered step-by-step path guide.
5. Want to explore the app right away without linking a folder? Tap **Try with Sample Photos**.

| Step 1 — Connect Folders | Built-In OEM Folder Path Guide |
| :---: | :---: |
| <img src="docs/screenshots/01-onboarding-connect.png" width="260" alt="Connect Folders" /> | <img src="docs/screenshots/02-oem-folder-guide.png" width="260" alt="OEM Path Guide" /> |

---

### Step 2: Choose Your Background Sync Mode

On **Step 2 of 2**, choose how DocFrame handles new document photos going forward:

- **Auto-Save in Background *(Recommended)*:** New document photos are quietly copied straight to `Pictures/DocPhotoGallery` in the background—you never even need to open DocFrame again.
- **Quick Save Notification:** DocFrame posts a silent notification (*"X new document photos found"*) with a single **Save All** action button. Tap **Save All** directly from your notification shade to save without opening the app. *(Android 13+ requests notification permission only when you pick this mode.)*
- **Manual Only:** Background scanning stays paused until you open DocFrame.

> **Pro Tip (shown in-app):** Open your messaging app → **Settings → Storage and data → When connected on Wi-Fi → Documents** so full-resolution document photos auto-download and DocFrame can pick them up automatically.

<p align="center">
  <img src="docs/screenshots/03-onboarding-sync-modes.png" width="280" alt="Choose Sync Mode" />
</p>

---

### Step 3: Browse & Filter Your Document Photos

Once inside the Gallery:
- Cached photos appear **instantly on cold start** while DocFrame silently refreshes connected folders in the background.
- Use the top filter chips to slice by status (**All**, **Unsaved**, **Saved**) or source (**All**, **Standard**, **Business**).
- Tap the **Refresh** icon in the top bar anytime to trigger an immediate scan.

<p align="center">
  <img src="docs/screenshots/04-gallery-grid.png" width="280" alt="Gallery Grid with Filters" />
</p>

---

### Step 4: Save One, Save Selected, or Save All Unsaved

DocFrame gives you three effortless ways to copy photos into your phone's Gallery (`Pictures/DocPhotoGallery`):

1. **Save All Unsaved:** Tap the floating **Save All Unsaved (N)** button at the bottom right. A live progress indicator tracks the batch, and once complete every saved photo gets a green checkmark badge.
2. **Multi-Select Specific Photos:** **Long-press** any thumbnail to enter multi-select mode, tap additional photos (or tap the **Select All** icon in the top bar), then tap **Save Selected (N)**.
3. **Zero Duplicates:** Already-saved photos are automatically skipped on repeated manual or background runs.

| Long-Press to Multi-Select | Saved Confirmation & Checkmarks |
| :---: | :---: |
| <img src="docs/screenshots/05-gallery-multiselect.png" width="260" alt="Multi-Select Photos" /> | <img src="docs/screenshots/07-gallery-saved.png" width="260" alt="Saved Photos Confirmation" /> |

---

### Step 5: Full-Screen Zoom Viewer & Sharing

Tap any photo in the grid to open the immersive full-screen viewer:
- **Swipe horizontally** between photos.
- **Pinch-to-zoom** (up to 4×) or **double-tap** to toggle 2.5× zoom; single-tap to hide/show controls.
- Inspect the filename, source, file size, and timestamp in the top overlay.
- Tap **Share** to send directly via Android's Share Sheet, or tap **Save to Gallery** to export just that photo.

<p align="center">
  <img src="docs/screenshots/06-photo-viewer.png" width="280" alt="Full-Screen Photo Viewer" />
</p>

---

### Step 6: Manage Folders, Cache & Privacy in Settings

Tap the **Settings** gear icon in the top-right corner of the Gallery to:
- **Connect, Reconnect, or Disconnect** WhatsApp and WhatsApp Business folders independently (if Android ever revokes a folder URI permission, a 1-tap **Reconnect Folder** banner also appears directly in the Gallery).
- Switch your **Background Sync Mode** at any time or run **Scan Folders Now**.
- Inspect and clear the **Thumbnail Cache** or toggle **Sample Demo Photos**.
- Read the full **Privacy Policy** right inside the app.

| Settings | In-App Privacy Policy |
| :---: | :---: |
| <img src="docs/screenshots/08-settings.png" width="260" alt="Settings Screen" /> | <img src="docs/screenshots/09-privacy-policy.png" width="260" alt="Privacy Policy Screen" /> |

---

## Technical Architecture

| Layer | Implementation |
| :--- | :--- |
| **UI & Navigation** | Native Kotlin, Jetpack Compose, Material 3, mandatory Edge-to-Edge (`enableEdgeToEdge()`), predictive back (`enableOnBackInvokedCallback="true"`), Navigation Compose |
| **SDK Targets** | `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36` (Android 16) |
| **SAF Scanner** | [`SafDocumentScanner.kt`](app/src/main/java/com/docframe/gallery/data/saf/SafDocumentScanner.kt) — Direct `DocumentsContract.buildChildDocumentsUriUsingTree()` 6-column projection on `Dispatchers.IO` (no `DocumentFile`) |
| **Local Cache & Dedup** | Room (`2.8.4`, KSP) — `cached_photos` + `exported_photos` (`(documentId, lastModified)` composite key) + chunked diff sync (`SyncDiffCalculator`) |
| **Thumbnails** | Coil 3 (`3.4.0`, local-only — no network module) with custom [`SafThumbnailFetcher.kt`](app/src/main/java/com/docframe/gallery/data/image/SafThumbnailFetcher.kt) (`getDocumentThumbnail` + `ImageDecoder`/EXIF downsampled fallback + 256 MB disk cache) |
| **Atomic Export** | [`MediaStoreExporter.kt`](app/src/main/java/com/docframe/gallery/data/export/MediaStoreExporter.kt) — `IS_PENDING = 1 -> 0` (API 29+), `.tmp` atomic rename + `MediaScannerConnection` (API 24–28), `StatFs` low-storage protection |
| **Background Work** | WorkManager (`2.11.0`) — `DocumentSyncWorker` (15-min periodic with battery & storage constraints), `QuickSaveActionReceiver`, `QuickSaveExportWorker` |
| **Preferences** | Jetpack DataStore (`1.3.0`) for persisted folder URIs, sync mode, onboarding state, and notification signature deduplication |

---

## Privacy & Permissions

| Permission | Purpose |
| :--- | :--- |
| `POST_NOTIFICATIONS` | Requested lazily on Android 13+ **only** if you enable Quick Save Silent Notification mode. |
| `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) | Used strictly on Android 7.0–9 to write exported copies to `Pictures/DocPhotoGallery`. |
| **Not Declared** | `INTERNET`, `READ_MEDIA_IMAGES`, `MANAGE_EXTERNAL_STORAGE` are **completely absent** from the app manifest. |

---

## Build From Source

### Prerequisites
- **JDK 17** (e.g., Eclipse Temurin 17)
- **Android SDK 36** (`platforms;android-36`, `build-tools;36.0.0`)

### Commands

```bash
# Clone the repository
git clone https://github.com/Harsh-1196/docframe.git
cd docframe

# Run all unit tests
./gradlew testDebugUnitTest

# Build debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug
```

On Windows PowerShell:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

---

## Disclaimer

DocFrame is an independent, 100% offline open-source utility and is **not affiliated with, endorsed by, or connected to WhatsApp LLC or Meta Platforms, Inc.**
