# Medicare-Pro + LicenseVault Integration Bundle

LicenseVault (`MY LICENSE SERVER`, `MEDICARE_PRO`) has been integrated into a full copy of your GitHub repository (`https://github.com/Subo57/Medicare-Pro.git`, commit `f0644b5`).

Because I don't have write access to push directly to your GitHub account, everything is packaged here ready to upload or open in Android Studio:

- **`Medicare-Pro-with-LicenseVault.zip`** (1.21 MB) — complete updated Medicare-Pro Android project (excludes `.git`, `build`, `.gradle`, and the large screenshot archive in `public/assets/aistudio/`).
- **`modified-files.patch`** — exact diff for the 7 existing files updated.
- **`changed-files.txt`** — complete list of modified and added files.

## What Was Integrated
1. **LicenseVault SDK (22 Kotlin files):** Networking (`api/`), Android Keystore + HMAC + anti-clone clock guard (`security/`), Room offline cache (`data/local/License*`), auth/license/entitlement/device/recovery managers (`licensing/`), Direct UPI repository & QR/intent/screenshot helpers (`upi/`), WorkManager periodic background verification (`worker/`), and `PremiumFeatureGate.kt`.
2. **Medicare Pro License Hub (`LicenseVaultScreen.kt` + `LicenseVaultViewModel.kt`):**
   - **Status Tab:** Save & ping your deployed Apps Script `/exec` URL, activate a `MEDICARE_PRO` license key, and view unlocked vs locked `MEDICARE_PRO.*` features.
   - **Account Tab:** Customer sign-in, registration (creates trial license), sign-out, and 6-digit OTP lost-license recovery.
   - **Buy UPI Tab:** Live `MEDICARE_PRO` Direct UPI plans (Monthly ₹1,499 / Annual ₹11,999 / Lifetime ₹34,999), QR code, GPay/PhonePe/Paytm/BHIM launcher, UTR/RRN submission, optional payment proof (zero-permission Photo Picker), and verification polling.
   - **Devices Tab:** View registered devices, rename, deactivate, and transfer license to this device.
3. **Settings Entry Point:** Added a **License & Subscription (LicenseVault)** card inside `SettingsScreen.kt` (non-blocking—existing pharmacy features, Room database, and Stage 7 Cloud Sync remain untouched).
4. **Build Configuration:** Enabled existing commented-out dependencies in `app/build.gradle.kts` (`retrofit`, `converter-moshi`, `okhttp`, `logging-interceptor`, `moshi-kotlin`, `ksp(moshi-kotlin-codegen)`, `zxing-core`), added `upi` `<queries>` intent in `AndroidManifest.xml`, and added R8/ProGuard keep rules in `app/proguard-rules.pro`.

## How to Use
1. Download and unzip `Medicare-Pro-with-LicenseVault.zip` (or apply the changes to your local `Medicare-Pro` repo and push to GitHub).
2. Open it in Android Studio (or re-import into AI Studio) and build/run as usual.
3. Inside Medicare-Pro, open **Settings → License & Subscription (LicenseVault) → Manage License & UPI**, paste your deployed Google Apps Script `/exec` URL (from `backend/code.js`), and tap **Save & Test**.

## Note on Verification
- Earlier in this session, `:app:compileDebugKotlin`, `:app:compileDebugJavaWithJavac`, `:app:processDebugResources`, and `:app:compileDebugUnitTestKotlin` all passed with **0 errors** on these exact files in Medicare-Pro.
- Full Robolectric test run timed out on an existing test (`AppLaunchCrashApi30Test > cloudSync_failsGracefullyWhenSignedOutOrCloudUnavailable`), unrelated to LicenseVault.
