# Fab Auto Claimer — Android (v1.0.0 MVP)

Native Kotlin + Jetpack Compose Android app ported from Fab Auto Claimer v1.10.10.

## Features Included (Phase 1 MVP)
- **WebView Login & Cookie Bridge:** Sign in to Fab/Epic inside the app; cookies & `fab_csrftoken` sync automatically with OkHttp.
- **Auto Promos (Top 3):** Scrapes `fab.com/limited-time-free`, checks `/i/users/me/listings-states`, claims via Fast API (`POST /add-to-library`) or offscreen Ghost WebView with 1.5s fast ownership polling.
- **Sniper:** Track Fab listing & bundle URLs (including bundle child-listing ownership checks).
- **4-Hour Background Sweep:** Scheduled via Android `WorkManager` (`FAB_AUTO_SWEEP_4H`) with completion notifications.
- **My Library & Logs:** Room-backed storage with 12-category filtering (`3D`, `Mats`, `Sprites`, `HDRI`, `Anim`, `Audio`, `VFX`, `UI`, `Sys`, `Tmpl`, `Plug`, `Tuts`).
- **Cloudflare Handling:** Automatically surfaces the WebView dialog if Turnstile CAPTCHA triggers.

## How to Build the `.apk`
### Option 1: GitHub Actions (No Android Studio Needed)
1. Create a new GitHub repository and push this folder.
2. Go to the **Actions** tab → **Build Fab Auto Claimer APK** → **Run workflow**.
3. Download **`fab-auto-claimer-android-debug-apk`** from the workflow artifacts and install on your Android phone.

### Option 2: Android Studio (Local PC)
1. Open this folder in Android Studio (JDK 17).
2. Let Gradle sync, then run **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. Grab the APK from `app/build/outputs/apk/debug/app-debug.apk`.
