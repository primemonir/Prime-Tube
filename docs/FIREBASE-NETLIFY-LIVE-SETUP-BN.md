# PRIME TUBE — Firebase + Netlify Live Setup (বাংলা)

এই Runbook Phase 4-এর Live Integration চালু করার জন্য। **কোনো Private Key, Service Account JSON, Keystore Password বা OAuth Client Secret Chat/ZIP/GitHub-এ দেবেন না।** Firebase Project `prime-tube-bd`-ই ব্যবহার করবেন; নতুন Project তৈরি করবেন না। Android Package ID `app.primetube`, Namespace `io.github.aedev.flow` অপরিবর্তিত থাকবে।

## শুরু করার আগে

- Firebase Console: https://console.firebase.google.com/project/prime-tube-bd/overview
- Netlify Site: https://app.netlify.com/sites/primetube-admin/configuration/env
- Android-এর Release Keystore আপনার নিজের নিরাপদ মেশিনে থাকতে হবে।
- GitHub Actions Secrets/Variables ব্যবহার করলে একই Secret Netlify-তে অপ্রয়োজনে কপি করবেন না।

## ১) Firebase-এ Android App Register

1. Firebase Console → Project Overview → ⚙ Project settings → General।
2. Your apps অংশে Android আইকন / Add app চাপুন।
3. Android package name-এ হুবহু `app.primetube` লিখুন।
4. App nickname দিন `Prime Tube Android`। SHA-1 ঐচ্ছিক হলেও SHA-256 পরের ধাপে যোগ হবে।
5. Register app চাপুন।
6. Firebase যে Android App ID দেখাবে সেটি কপি করে নিরাপদ Project Notes-এ রাখুন। এটি `1:<project-number>:android:<hash>` ধরনের; Web App ID নয়।
7. এই Source-এ FirebaseOptions BuildConfig থেকে তৈরি হয়; Google Services Gradle Plugin ব্যবহার করা হয়নি। তাই `google-services.json` এখানে বাধ্যতামূলক নয়। Android App ID, API Key, Project ID এবং Sender ID BuildConfig Environment Variable দিয়ে দিতে হবে।

## ২) Google Sign-In Provider Enable

1. Firebase Console → Build → Authentication → Get started।
2. Sign-in method / Sign-in providers → Google → Enable।
3. Project support email নির্বাচন করুন → Save।
4. Authentication → Settings → Authorized domains-এ `primetubedash.netlify.app` আছে কি না দেখুন; না থাকলে Add domain করুন।

## ৩) OAuth Web Client ID সংগ্রহ

1. Firebase Console → Authentication → Sign-in method → Google → Web SDK configuration অংশ দেখুন।
2. Web client ID কপি করুন; এটি `....apps.googleusercontent.com` দিয়ে শেষ হবে।
3. Android OAuth flow-এর `PRIME_TUBE_GOOGLE_WEB_CLIENT_ID` BuildConfig/CI variable-এ দিন। Web Client ID Public identifier, কিন্তু Client Secret নয়।
4. Android-এর `google-services.json` ও Web Client ID একই Firebase Project-এর কি না মিলিয়ে নিন।

## ৪) Release SHA-256 Fingerprint যোগ

নিজের Release Keystore থেকে SHA-256 বের করুন:

```bash
keytool -list -v -keystore /secure/path/prime-tube-release.keystore -alias YOUR_RELEASE_ALIAS
```

- `SHA256:` লাইনের Fingerprint কপি করুন। Keystore বা Password কাউকে পাঠাবেন না।
- Firebase Console → Project settings → General → Your apps → Prime Tube Android → SHA certificate fingerprints → Add fingerprint।
- Release SHA-256 যোগ করে Save করুন। Play Store App Signing ব্যবহার করলে Play Console → Setup → App integrity → App signing key certificate-এর SHA-256-ও যোগ করুন। Upload key এবং App signing key আলাদা হতে পারে।

## ৫) Play Integrity App Check Configure

1. Firebase Console → Build → App Check → Apps → Prime Tube Android।
2. Play Integrity provider নির্বাচন করে Register করুন।
3. Google Play Console-এ একই Application ID `app.primetube` এবং Play Integrity API access সঠিক আছে নিশ্চিত করুন।
4. প্রথমে Monitoring/Unenforced অবস্থায় রাখুন; Debug/CI-তে App Check Debug Provider আলাদা করে সীমিত রাখুন।
5. Real Play-signed build থেকে Valid App Check Token পাওয়া এবং Backend-এ যাচাই সফল না হওয়া পর্যন্ত Enforcement চালু করবেন না।

## ৬) Netlify Public Firebase Web Variables

Netlify → Site configuration → Environment variables → Add a variable। নিচের Public Web SDK config values Firebase Project settings → General → Web app থেকে নিন:

```text
VITE_FIREBASE_API_KEY=<Firebase Web API key>
VITE_FIREBASE_AUTH_DOMAIN=prime-tube-bd.firebaseapp.com
VITE_FIREBASE_PROJECT_ID=prime-tube-bd
VITE_FIREBASE_APP_ID=<Firebase Web App ID>
VITE_FIREBASE_MESSAGING_SENDER_ID=517511455514
```

এগুলো Web Client configuration; Service Account Secret নয়। API Key-তে API/referrer restrictions প্রয়োগ করুন।

## ৭) Netlify Server-only Secrets ও Admin UID

Netlify → Site configuration → Environment variables-এ Server-side scope দিন:

```text
FIREBASE_PROJECT_ID=prime-tube-bd
FIREBASE_SERVICE_ACCOUNT_JSON=<paste service-account JSON in Netlify UI only>
ADMIN_UID_ALLOWLIST=<Firebase Authentication UID, comma-separated if multiple>
ANDROID_FIREBASE_APP_ID=<Android App ID from Step 1>
```

Service Account তৈরি/ডাউনলোড করতে Firebase Console → Project settings → Service accounts → Generate new private key। JSON শুধু Netlify UI-তে Secret হিসেবে পেস্ট করুন; Git, Chat, ZIP, `.env.example` বা Client-side variable-এ নয়। Admin UID পেতে Authentication → Users → সংশ্লিষ্ট Admin User → UID কপি করুন। Email-কে UID হিসেবে ব্যবহার করবেন না।

## ৮) Android Ingestion / App Check Environment

Netlify-তে নিচের Variable যোগ করুন:

```text
ANDROID_INGESTION_ENABLED=false
ANDROID_APP_CHECK_REQUIRED=true
FCM_DISPATCH_ENABLED=false
```

প্রথমে Ingestion বন্ধ রাখুন। Firebase Android App registration, App Check Token validation, UID allowlist, FID registration এবং Consent Revocation Emulator/Real Device-এ যাচাই করুন। সব ঠিক হলে অনুমোদিত Release Window-তে `ANDROID_INGESTION_ENABLED=true` করুন। FCM Live Delivery Test সফল হওয়ার আগে `FCM_DISPATCH_ENABLED=false`-ই থাকবে।

## ৯) Deploy, Build ও Live Smoke Test

Android GitHub Release Build-এর জন্য CI runner-এ নিচের Environment Variable/Secret দিন (Firebase API Key ও App ID public client config; Keystore/Password secret):

```bash
export PRIME_TUBE_ADMIN_BRIDGE_ENABLED=true
export PRIME_TUBE_ADMIN_API_BASE_URL=https://primetubedash.netlify.app
export PRIME_TUBE_FIREBASE_API_KEY="<Firebase Web API key>"
export PRIME_TUBE_FIREBASE_APP_ID="<Android App ID from Step 1>"
export PRIME_TUBE_FIREBASE_PROJECT_ID=prime-tube-bd
export PRIME_TUBE_FIREBASE_SENDER_ID=517511455514
export PRIME_TUBE_GOOGLE_WEB_CLIENT_ID="<OAuth Web Client ID>"
./gradlew :app:assembleGithubRelease :app:assembleFossRelease
./gradlew :app:testGithubReleaseUnitTest :app:testFossReleaseUnitTest
```

`PRIME_TUBE_ADMIN_BRIDGE_ENABLED=true` কেবল GitHub Release variant-এর জন্য; FOSS variant-এ Firebase Bridge Stub-ই থাকবে। Netlify Environment Variable পরিবর্তনের পর নতুন Deploy প্রয়োজন। Admin Dashboard directory-তে:

Admin Dashboard directory-তে:

```bash
npm ci
npm test
npm run lint
npm run build
```

Live smoke test-এর ক্রম:

1. Google Sign-In/Sign-Out; একই UID পুনরায় পাওয়া নিশ্চিত করুন।
2. Diagnostics Consent দিয়ে FID Device Register; Dashboard-এ শুধু অনুমোদিত Presence তথ্য দেখুন।
3. Offline অবস্থায় Diagnostics ও Push Consent Revoke করুন; Network ফিরলে Queue Sync এবং Server Revocation নিশ্চিত করুন।
4. Remote Config publish করুন; Android-এ Runtime Health Check শেষে `applied` ACK দেখুন। Failure হলে LKG Rollback এবং `rejected` ACK দেখুন।
5. FCM Foreground/Background/Killed-state Delivery এবং Client Receipt যাচাই করুন; তারপর আলাদা অনুমোদনে FCM Dispatch চালু করুন।
6. Signed APK দিয়ে OTA Hash/Certificate mismatch, Download Cancel, User Cancel, Installer Reject এবং Process Death পরীক্ষা করুন।
7. Monitoring সফল হওয়ার আগে App Check Enforcement বা Production Rollout বাড়াবেন না।

## Rollback / Emergency Disable

Netlify-তে `ANDROID_INGESTION_ENABLED=false` এবং `FCM_DISPATCH_ENABLED=false` করুন, তারপর Redeploy করুন। Android Remote Config-এ maintenance policy ব্যবহার করলে expiry-সহ দিন। OTA-তে আগের পরিচিত Release Manifest পুনঃপ্রকাশ করুন; ভিন্ন Signing Key-তে APK পাঠাবেন না।

**সীমা:** Firebase/Netlify Console-এ আপনার হয়ে এই Runbook-এর ধাপগুলো সম্পাদন করা হয়নি। প্রতিটি Live Step Console-এ সম্পন্ন ও Device থেকে যাচাই করার পরেই Production Gate বন্ধ হবে।

## ৯. GitHub Actions Release Signing Secrets (অত্যন্ত গুরুত্বপূর্ণ)

আগের CI workflow-এ signing password literal হিসেবে ছিল। সেটি বর্তমান workflow থেকে সরিয়ে GitHub Secrets-এ স্থানান্তর করা হয়েছে। যেহেতু পুরোনো workflow Git history-তে থাকতে পারে, পুরোনো password-কে exposed ধরে **release keystore-এর password rotate করুন**। Key pair/certificate বদলাবেন না—শুধু store/key password পরিবর্তন করলে signing certificate fingerprint অপরিবর্তিত থাকে।

Repository → **Settings → Secrets and variables → Actions → New repository secret** থেকে যোগ করুন:

- `RELEASE_KEYSTORE_BASE64`: release keystore-এর Base64 content
- `STORE_PASSWORD`: নতুন keystore password
- `KEY_ALIAS`: বিদ্যমান alias
- `KEY_PASSWORD`: নতুন key password

Keystore Base64 তৈরি (নিজের নিরাপদ workstation-এ):

```bash
base64 -w 0 release.keystore > release-keystore.base64
```

PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('release.keystore')) | Set-Content release-keystore.base64
```

Base64 ফাইল বা password chat, repository, issue, build log বা ZIP-এ দেবেন না। GitHub Actions workflow secret অনুপস্থিত থাকলে APK unsigned হতে পারে; ওই artifact কখনো distribute বা OTA-তে ব্যবহার করবেন না। Signed release artifact তৈরি করতে চারটি secret-ই আবশ্যক।

বর্তমান CI workflow Admin Node tests/lint এবং Android GitHub/FOSS Release Unit Tests, Android Lint ও APK assembly চালায়। GitHub Actions green না হওয়া পর্যন্ত CI gate বন্ধ বলে গণ্য হবে না।
