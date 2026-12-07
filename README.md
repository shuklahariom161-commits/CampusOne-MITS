# CampusOne

**One Campus. One Community.**

CampusOne is an Android communication and community platform built with Kotlin, Jetpack Compose, and Firebase for verified college students and faculty. It combines domain-verified Email OTP authentication, real-time 1:1 messaging with file sharing, public and private campus groups, 24-hour campus updates, and an integrated CampusOne AI assistant.

---

## Features

### 1. Email OTP Authentication & Role-Based Onboarding
- **Passwordless College Email OTP Login**: Users sign in directly with a 6-digit one-time verification code sent to their college email address (no Google Sign-In chooser required).
- **Automatic Role Detection**: Institutional email domains map automatically to immutable roles on the backend:
  - `@mitsgwl.ac.in` → `STUDENT`
  - `@mitsgwalior.in` → `FACULTY`
- **Hardened OTP Security**:
  - Salted HMAC-SHA256 OTP hashes stored in Firestore (never plain text).
  - 5-minute OTP expiration, single-use invalidation, 60-second resend cooldown, and max 5 verification attempts per code.
  - Per-email and per-IP rate limiting in Cloud Functions.
- **Auto-Provisioned Profiles**: Initial Firestore profile documents (`users`, `directory_profiles`, and `connections`) are created server-side upon successful OTP verification, followed by onboarding details (department, year/designation, interests).

### 2. Direct Messaging & File Sharing
- **1:1 Real-Time Chat**: Direct messaging between connected campus members with unread indicators, message management, and connection requests.
- **Rich Media & Document Attachments**: Send and preview images, PDFs, Office documents (`doc`, `docx`, `xls`, `xlsx`, `ppt`, `pptx`), text/CSV files, and ZIP archives (up to 25 MB) backed by Firebase Storage.

### 3. Campus Groups (Public & Private)
- **Public Groups**: Discoverable across CampusOne with name, profile picture, description, and member count; users can send join requests for creator approval.
- **Private Groups**: Hidden from public discovery and search; invite-only via unique invitation links with support for:
  - Copying, regenerating, and disabling invitation links
  - Sharing directly via CampusOne messages or connections
- **Group Management & Chat**: Custom group avatars, member directory, join-request moderation, role controls, and real-time group messaging with attachments.

### 4. Updates & Central Statuses
- **24-Hour Campus Updates**: Ephemeral status posts for announcements and campus life with privacy controls and viewer analytics.
- **Faculty Central Statuses**: Highlighted official announcements reserved for verified faculty accounts.

### 5. CampusOne AI Assistant
- Powered by **Firebase AI Logic** (`Firebase.ai`) and protected by **Firebase App Check** (no client-side Gemini API key required).
- Uses `gemini-4-hydrogen` with automatic fallback to `gemini-3.5-flash-lite`, accessible from the Chat and Updates screens via `CampusAiAssistantSheet`.

### 6. Profile, Connections & Safety
- Adaptive Material 3 UI (`Compact`, `Medium`, and `Expanded` layouts with `NavigationBar` / `NavigationRail`).
- Dark navy and cyan theme, profile photo uploads, connection management, notification sheet, blocking/reporting, and moderation controls.

---

## Tech Stack & Architecture

- **Android App**: Kotlin, Jetpack Compose, Material Design 3, Navigation Compose, Coroutines & StateFlow (MVVM)
- **Networking & Media**: Ktor / `HttpURLConnection`, Coil, Android Photo Picker (`PickVisualMedia`)
- **Backend & Cloud**:
  - **Firebase Authentication** (Custom tokens minted after OTP verification)
  - **Cloud Firestore** (Enterprise database `ai-studio-android-campuson-786955c1-2921-490a-b909-82c8725b6f66`)
  - **Firebase Storage** (Chat files, group files, group avatars, profile pictures)
  - **Firebase Cloud Functions (Node.js 20)** (`sendEmailOtp`, `verifyEmailOtp`)
  - **Firebase AI Logic & App Check**

---

## Project Structure

```text
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/java/com/example/
│       │   ├── MainActivity.kt
│       │   ├── data/
│       │   │   ├── AppCheckInit.kt
│       │   │   ├── AuthHelper.kt
│       │   │   ├── CampusModels.kt
│       │   │   ├── CampusRepository.kt
│       │   │   ├── ChatFileManager.kt
│       │   │   ├── FirestoreErrorHandler.kt
│       │   │   ├── MediaUtils.kt
│       │   │   └── MessagingAndFeedRepository.kt
│       │   ├── ui/
│       │   │   ├── components/
│       │   │   ├── screens/
│       │   │   │   ├── AuthAndOnboardingScreens.kt
│       │   │   │   ├── CampusAiAssistantSheet.kt
│       │   │   │   ├── ChatScreens.kt
│       │   │   │   ├── ConnectionsSheet.kt
│       │   │   │   ├── GroupDialogs.kt
│       │   │   │   ├── GroupsScreen.kt
│       │   │   │   ├── NotificationsAndAdminSheets.kt
│       │   │   │   ├── StatusViewerAndAnalytics.kt
│       │   │   │   ├── UpdatesScreen.kt
│       │   │   │   └── YouProfileScreen.kt
│       │   │   └── theme/
│       │   └── viewmodel/
│       │       ├── CampusAiViewModel.kt
│       │       ├── CampusViewModel.kt
│       │       └── UiState.kt
│       └── test/java/com/example/         # Unit & Robolectric tests
├── functions/
│   ├── .env.example
│   ├── index.js                           # sendEmailOtp & verifyEmailOtp Cloud Functions
│   ├── otpCore.js                         # Domain policy, HMAC OTP hashing & validation logic
│   ├── otpCore.test.js                    # Node built-in test suite
│   └── package.json
├── .env.example                           # Android Secrets Gradle Plugin placeholder
├── .firebaserc
├── firebase.json
├── firestore.rules
├── firestore.test.js
└── storage.rules
```

---

## Setup & Configuration

### 1. Android Environment Configuration
1. Copy `.env.example` to `.env` (or set the variable in the **Secrets** panel in Google AI Studio):
   ```env
   OTP_FUNCTIONS_BASE_URI=https://us-central1-gen-lang-client-0996973026.cloudfunctions.net
   ```
   > **Note:** No `GEMINI_API_KEY` is needed; CampusOne AI uses Firebase AI Logic (`Firebase.ai`) and App Check.
2. Ensure `app/google-services.json` matches your Firebase project (`gen-lang-client-0996973026`).

### 2. Firebase Cloud Functions (Email OTP Backend)
> **Important:** Live Email OTP delivery requires deploying `functions/` to Firebase with your secrets configured.

1. Install dependencies in `functions/`:
   ```bash
   npm --prefix functions install
   ```
2. Create `functions/.env` from `functions/.env.example`:
   ```env
   FIRESTORE_DATABASE_ID=ai-studio-android-campuson-786955c1-2921-490a-b909-82c8725b6f66
   OTP_FROM_EMAIL=CampusOne <onboarding@resend.dev>
   ```
   *(Optional: if using SMTP instead of Resend, uncomment `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, and `SMTP_PASS` in `functions/.env`.)*
3. Configure Firebase Secret Manager secrets and deploy:
   ```bash
   firebase login
   firebase use gen-lang-client-0996973026
   firebase functions:secrets:set OTP_PEPPER
   firebase functions:secrets:set RESEND_API_KEY
   firebase deploy --only functions
   ```
4. Deploy Firestore and Storage security rules if modified:
   ```bash
   firebase deploy --only firestore:rules,storage
   ```

---

## Building & Testing

### Cloud Functions Unit Tests
```bash
npm --prefix functions test
```

### Android Build & Tests
```bash
# Build debug APK
gradle assembleDebug

# Run JVM unit tests
gradle :app:testDebugUnitTest
```

### Security Rules Tests
Firestore rules tests are located in `firestore.test.js` and can be run against the Firebase Emulator Suite configured in `firebase.json`.
