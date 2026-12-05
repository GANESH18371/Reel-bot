# ReelBot — Hinglish Sad-Shayari Reel & Story Studio

ReelBot is a native Android application (Kotlin + Jetpack Compose + `MediaCodec` H.264/AAC video renderer) that creates one Hinglish sad-shayari Instagram Reel and Story per day.

> **Note on Project Structure:** Because ReelBot is already built natively as an Android Gradle project (not a web/React app), no Capacitor/WebView wrapper is required—Gradle builds the APK directly from the repository root, renders true `720x1280` 30fps H.264/AAC `.mp4` videos natively on-device, and grants microphone & Wake Lock permissions cleanly.

## Security & API Keys

- **Zero hardcoded keys:** No Gemini, ElevenLabs, Cloudinary, Instagram, or Cloudflare keys are stored in the repository or required at build time.
- All credentials are entered inside the **Settings** tab on your phone and saved locally on-device only.
- Cloudinary uploads automatically use the `f_mp4,vc_h264,ac_aac` `.mp4` delivery URL format for guaranteed Instagram Graph API compatibility.

## How to Build & Download the APK via GitHub Actions

1. **Create a Private Repository**
   - Go to [github.com/new](https://github.com/new), name the repository (e.g. `reelbot-android`), set visibility to **Private**, and click **Create repository**.

2. **Upload & Push the Code**
   - Export/unzip this project locally (or initialize git in the project folder) and push to `main`:
     ```bash
     git init
     git add .
     git update-index --chmod=+x gradlew
     git commit -m "Initial ReelBot Android project"
     git branch -M main
     git remote add origin https://github.com/<your-username>/reelbot-android.git
     git push -u origin main
     ```

3. **Open GitHub Actions**
   - Open your repository on GitHub and click the **Actions** tab.
   - The **Build Android APK** workflow (`.github/workflows/build-apk.yml`) starts automatically on every push to `main` (and can also be triggered manually via **Run workflow**).

4. **Download the APK from Releases**
   - Once the workflow shows a green checkmark, go to the **Releases** section on the right sidebar of your repository.
   - Open the latest release tagged **`build-<run_number>`** and download **`app-debug.apk`** (it is also available under the workflow run's **Artifacts**).
   - Install `app-debug.apk` on your Android phone, open **Settings** inside ReelBot, and follow the built-in Setup Checklist.
