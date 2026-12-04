# Simmer

Personal mobile recipe organizer for saving, organizing, scaling, cooking, and shopping recipes from social media and the web. All recipes, folders, grocery lists, and preferences are stored locally on the device using Room.

## Build an APK in Android Studio

### Prerequisites
- **Android Studio** (Meerkat / Ladybug or newer) with **Android SDK Platform 36** and **JDK 11+** (or Android Studio's bundled JetBrains Runtime).

### 1. Open the repository
1. Clone this repository from GitHub (`git clone <repo-url>`).
2. Open the project folder in **Android Studio** (**File > Open...**).
3. Wait for Gradle sync to finish. On first sync, `app/build.gradle.kts` automatically decodes `debug.keystore.base64` into `debug.keystore` so debug signing works out of the box.

### 2. Build a Debug APK
- **Android Studio UI**: **Build > Build App(s) / APK(s) > Build APK(s)**
  - Output APK path: `app/build/outputs/apk/debug/app-debug.apk`
- **Command Line**:
  - macOS / Linux: `./gradlew :app:assembleDebug`
  - Windows: `gradlew.bat :app:assembleDebug`

### 3. Build a Signed Release APK
- **Android Studio UI**: **Build > Generate Signed App Bundle / APK...** -> select **APK**, choose or create your upload keystore, and select the `release` build variant.
- **Command Line / CI** (uses environment variables configured in `app/build.gradle.kts`):
  ```bash
  export KEYSTORE_PATH=/path/to/my-upload-key.jks
  export STORE_PASSWORD=your_store_password
  export KEY_PASSWORD=your_key_password
  ./gradlew :app:assembleRelease
  ```
  - Output APK path: `app/build/outputs/apk/release/app-release.apk`

## Recipe Import & Optional Firebase AI Logic Setup

- **On-device parsing (no Firebase required)**:
  - Website links with Schema.org `Recipe` JSON-LD and pasted recipe captions/ingredient lists are parsed locally on-device.
  - You can also enter recipes manually or load a clearly labeled sample placeholder draft from the Import screen.
- **Optional Cloud AI extraction (social videos, audio, screenshots)**:
  - Cloud AI uses **Firebase AI Logic** (`com.google.firebase:firebase-ai`) protected by **Firebase App Check**.
  - When running a standalone APK built in Android Studio without a registered App Check token, the app skips invalid debug tokens and uses on-device parsing + clear fallback prompts instead of throwing `"Firebase App Check token is invalid."`.
  - To enable Firebase AI Logic in **debug** builds on a physical device or emulator outside AI Studio:
    1. Ensure `app/google-services.json` matches your Firebase Android app (`applicationId`: `com.aistudio.simmer.krtpxw`).
    2. Register an App Check debug token in Firebase Console and paste it into `app/src/main/res/values/strings.xml`:
       ```xml
       <string name="firebase_appcheck_debug_token" translatable="false">YOUR_DEBUG_TOKEN</string>
       ```
    3. For **release** builds, `app/src/main/res/values/firebase_applet_config.xml` already configures `recaptcha_site_key` for `RecaptchaAppCheckProviderFactory`.
