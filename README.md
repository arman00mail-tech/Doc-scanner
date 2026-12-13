# DocuScan — Offline Document Scanner & PDF Studio

**Developer:** Arman Hossen  
**Package:** `com.aistudio.docuscan.xkmqvr`  
**Minimum SDK:** Android 7.0 (API 24) • **Target SDK:** API 36

---

## Key Features

### 1. Camera Document Scanner (Offline)
- CameraX high-resolution capture with live OpenCV edge detection (`Canny` + `findContours` + `approxPolyDP`) and real-time quadrilateral overlay.
- Auto-capture stability detection and Manual capture mode.
- Automatic perspective warp (`warpPerspective`) and interactive 4-corner manual adjustment.
- Multi-page scanning, page retake/replacement, flashlight control, zoom slider, and multi-image gallery import via Android Photo Picker.

### 2. Image Enhancement & Filters
- 8 filter presets: Original, Black & White (Adaptive Threshold), Grayscale, Color, Magic Color (CLAHE), Lighten, Darken, and Document Enhancement.
- Independent adjustment sliders & toggles: Brightness, Contrast, Sharpness, Saturation, Noise Reduction (Bilateral Filter), Shadow Removal, Background Cleanup, and Image Quality Enhancement.

### 3. PDF Creator & Editor Suite
- Page sizes: A1, A2, A3, A4, A5, A6, Letter, Legal, Executive, and Custom dimensions (mm).
- Portrait/Landscape orientation, margins, quality compression, AES password protection, custom metadata, and live page preview before saving.
- Full PDF tools (`pdfbox-android` + `PdfRenderer` + `PrintManager`): Merge, Split, Extract Pages, Delete Pages, Rearrange Pages, Rotate Pages, Add Image/Text Overlay, Diagonal Watermark, Page Numbers, Compress PDF, PDF to JPG/PNG, Images to PDF, Unlock Password-Protected PDFs, and Direct Android Printing.

### 4. Offline OCR (English & Bangla)
- Offline English recognition (ML Kit Text Recognition + Tesseract `eng`).
- Offline Bangla & Bilingual (`বাংলা + English`) recognition via bundled `ben.traineddata` and `eng.traineddata` (`Tesseract4Android`).
- Search recognized text, edit inline, copy to clipboard, and export `.txt` via Storage Access Framework or Share Sheet.

### 5. Document Manager & Security
- Room-backed folders & subfolders, rename/delete/move/copy, search by filename or OCR text, sort by name/date/size, Grid/List toggle, favorites, pinning, recent docs, and multi-select batch share/delete/move.
- Biometric & PIN App Lock, Private Secure Vault, and optional ZIP / Google Drive / Dropbox backup & restore.

### 6. QR / Barcode & Image Tools
- Live CameraX + ML Kit QR/Barcode scanning, gallery QR detection, URL confirmation dialog, and custom-colored QR code generator (save/share PNG).
- Image resize, rotate, compress, enhance, watermark, and batch conversion between JPG, JPEG, PNG, and WEBP.

---

## Build & APK Instructions

1. Open the project in **Android Studio** (or build via Gradle CLI).
2. Ensure JDK 11+ and Android SDK Platform 36 are installed (`ANDROID_SDK_ROOT` configured).
3. Build a debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`
4. Run local JVM & Robolectric unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
5. Build a release APK / AAB (with signing environment variables configured):
   ```bash
   ./gradlew assembleRelease bundleRelease
   ```

## GitHub Actions Automated APK Build

This repository includes `.github/workflows/build-apk.yml`, which automatically runs unit tests and builds `DocuScan-debug.apk` on every push or manual trigger:

1. Push this project to GitHub (or use AI Studio's **Push to GitHub** option).
2. Open the **Actions** tab in your GitHub repository -> **Build DocuScan Android APK**.
3. Wait for the workflow to finish, then download **DocuScan-Debug-APK** from the **Artifacts** section at the bottom of the run summary.
4. *(Optional)* To also build a signed release APK, add repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub **Settings -> Secrets and variables -> Actions**.

