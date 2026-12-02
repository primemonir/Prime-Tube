# PRIME TUBE — Phase 4 Source Closure Report

> **পরবর্তী sequencing update (১৮ নভেম্বর ২০২৬):** ব্যবহারকারীর নির্দেশে Phase 5-এর source-level Final Hardening কাজ শুরু হয়েছে। এই সিদ্ধান্ত Phase 4-এর Firebase/Netlify, Gradle, CI ও physical-device production gates বন্ধ হয়েছে—এমন অর্থ নয়। Phase 4-এর বাকি external/runtime gates Phase 5 final acceptance-এর সময়ও বাধ্যতামূলক থাকবে।

তারিখ: ১৮ নভেম্বর ২০২৬  
স্ট্যাটাস: **চারটি requested Source Workstream-এ implementation যুক্ত; Production Readiness এখনো blocked by external configuration ও Android build/device verification।**

## 1. এই রাউন্ডে বাস্তবায়িত কাজ

### 1.1 Remote Config Runtime Apply / ACK

- `RemoteConfigRuntimeApplier` allowlisted `nav`, `maintenance`, `featureFlags` apply করে।
- Runtime snapshot SharedPreferences-এ atomic commit হয় এবং Compose shell SharedPreferences listener দিয়ে state refresh করে।
- Remote nav policy local user's hidden tabs পুনরায় চালু করে না; `Subscriptions` ও `Library` mandatory থাকে। `shorts`, `music`, `downloads`, `explore` flag সংশ্লিষ্ট navigation surface নিয়ন্ত্রণ করে।
- `newPlayer` flag `LocalRemoteNewPlayerEnabled` CompositionLocal-এ প্রকাশ করা হয়। বর্তমান Source-এ পৃথক legacy/new player engine switch নেই; তাই এটি runtime consumer contract, player-engine migration নয়।
- Maintenance Dialog non-dismissible; Firebase ID Token-এর `admin=true`, `role=admin` অথবা `primeTubeAdmin=true` Custom Claim থাকলে UI maintenance bypass দেওয়া হয়। এটি UI-only; backend authorization-এর বিকল্প নয়।
- `applied` ACK runtime snapshot health-check সফল হওয়ার পরেই যায়।
- Commit-এর সময় `pending_runtime_apply` durable marker লেখা হয়, তাই `received` ACK-এর পর Process Death হলেও পরের Worker Run-এ Apply পুনরায় শুরু হয়। `pending_applied_ack` Network retry-তে ACK হারানো ঠেকায়।
- Apply/health-check ব্যর্থ হলে LKG config restore বা defaults reset করে `rejected` ACK পাঠানো হয়।

### 1.2 Offline Consent Revocation Queue

- Diagnostics এবং Push Consent revoke হলে queue record SharedPreferences-এ synchronous `commit()` দিয়ে persist হয়।
- Record-এ `kind`, monotonic `epoch`, idempotency `eventId`, `createdAt` থাকে।
- Existing WorkManager network-constrained workers Online হলে Server Revocation পাঠায়। Server success-এর পর queue item remove হয়; Offline অবস্থায় queue record মুছে যায় না।
- Diagnostics/Push নতুন Consent দিলে পুরোনো Revocation Epoch আগে sync হয়; পরের Worker Run নতুন Consent Register করে।
- একই revoke event duplicate enqueue করলে duplicate queue item তৈরি হয় না।

### 1.3 OTA Installer / Lifecycle

- Existing Download Worker SHA-256, package ID এবং installed signing certificate match না করলে APK ফাইল Ready করে না।
- Installer PackageInstaller Session-এ `USER_ACTION_REQUIRED` ব্যবহার করে; Silent Install অনুমোদন করে না। Existing Update Screen-এর User Action flow ব্যবহার হয়।
- Install lifecycle state persist হয়; `STATUS_PENDING_USER_ACTION`, success, abort/cancel এবং rejected status record হয়।
- Process restart হলে submitted installer session-কে waiting state হিসেবে recover করা হয়; ২৪ ঘণ্টা pending থাকলে state timeout হয়।
- Pure lifecycle tests: success, user cancel, timeout, rejected, process death.

### 1.4 Firebase / Netlify Runbook

নতুন বাংলা Runbook: `docs/FIREBASE-NETLIFY-LIVE-SETUP-BN.md`। এতে Android App ID, OAuth Web Client ID, SHA-256, Play Integrity, Netlify public variables, server-only secrets, Admin UID, enable flags, build commands, live smoke tests ও rollback নির্দেশনা আছে।

## 2. Automated Verification

| Check | ফলাফল |
|---|---:|
| Admin Node Tests | ১৯০ total; ১৮৯ passed; ০ failed; ১ skipped |
| Admin Lint | ৭৭ JavaScript modules passed |
| XML Parser | ২৫১ XML files; ০ parse error |
| Kotlin parser diagnostics | পরিবর্তিত Kotlin source-এ `expecting` / syntax parser diagnostic ০ |
| Pure Kotlin OTA Lifecycle Compile | Passed |
| ZIP integrity | Final packaging-এর পর পুনরায় verify করতে হবে |

Skipped Node Test: Firebase Emulator-dependent Test; Emulator/CLI চালু না থাকায় skipped।

### Android Gradle Test / Build কেন চালানো যায়নি

`./gradlew :app:testGithubReleaseUnitTest :app:testFossReleaseUnitTest --no-daemon` চালানো হয়েছে। Wrapper Gradle 9.6.1 ডাউনলোড করতে গিয়ে `services.gradle.org` DNS `UnknownHostException` দিয়েছে। Android SDK/Gradle dependencies এই environment-এ পাওয়া যায়নি। তাই Android Kotlin Compile, Android Unit Test, APK Build, Instrumentation Test বা Physical Device E2E Pass দাবি করা হচ্ছে না।

## 3. Production Blockers (Source Code-এর বাইরে)

1. Firebase Android App Registration ও সঠিক Android App ID Build Environment-এ বসানো।
2. Google OAuth Web Client ID এবং Release SHA-256 Firebase Console-এ যুক্ত করা।
3. Play Integrity App Check provider configure ও Real Play-signed Build-এ token verify করা।
4. Netlify-তে `FIREBASE_SERVICE_ACCOUNT_JSON`, `ADMIN_UID_ALLOWLIST`, `ANDROID_FIREBASE_APP_ID` এবং Android enable flags সঠিকভাবে বসানো।
5. Firebase Emulator, Github Release ও FOSS Release Gradle Build/Test চালানো।
6. Real Android Device-এ Google Sign-In, Offline Revocation, Remote Config Apply/Reject/Rollback, FCM এবং OTA Installer E2E করা।
7. FCM dispatch এবং Android ingestion production flag কেবল smoke test সফল হওয়ার পর আলাদা approval-এ enable করা।

## 4. সীমাবদ্ধতা ও সততার নোট

- `newPlayer` flag runtime snapshot এবং `LocalRemoteNewPlayerEnabled`-এ প্রকাশিত। বর্তমান Android Source-এ পুরোনো/নতুন Player-এর দুইটি selectable engine নেই; তাই remote flag দিয়ে engine swap করা হয়নি। এটি ভুলভাবে সম্পন্ন বলে দেখানো হয়নি।
- Navigation feature flags সংশ্লিষ্ট root navigation tabs নিয়ন্ত্রণ করে; সব deep-link বা background entrypoint-এর domain-level feature lock এখনো Physical Device QA ছাড়া Production-complete বলা যাবে না।
- OTA lifecycle tests deterministic state-machine tests; PackageInstaller OS integration E2E নয়।
- Maintenance admin bypass শুধুমাত্র Firebase custom claim UI gate; server-side API authorization সর্বদা authoritative।
- Firebase/Netlify Console পরিবর্তন বা Production Deploy করা হয়নি। কোনো private credential/keystore ZIP-এ রাখা হয়নি।
- `applicationId=app.primetube`, `namespace=io.github.aedev.flow`, FOSS Firebase-free Stub Adapter, versionCode 19 ও versionName 3.0.0 অপরিবর্তিত রাখা হয়েছে।

## 5. Phase 4 Gate Decision

**Source implementation: requested four workstreams materially implemented.**  
**Production readiness: NOT VERIFIED / NOT READY.**

Phase 5 শুরু করার আগে Gradle Build, Firebase/Netlify setup, Emulator/Real Device QA এবং OTA/FCM E2E gate বন্ধ করতে হবে।
