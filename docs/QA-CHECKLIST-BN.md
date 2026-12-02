# Prime Tube: QA চেকলিস্ট ও অ্যাডমিন-প্যানেল কানেকশন

> এই ফাইলের সব ধাপ **আপনার ফোনে ও আপনার অ্যাকাউন্টে** করতে হবে। কোডে যা যাচাই হয়েছে তা কম্পাইল বা ডিভাইসে চালানো হয়নি, তাই প্রতিটি টিক আপনার নিজের চোখে দেখা দরকার।

## ক. কানেকশন সেটআপ (অ্যাপ ↔ অ্যাডমিন প্যানেল)

এই মানগুলো দুই পাশে **হুবহু এক** হতে হবে:

| অ্যাপ (GitHub Variables/Secrets) | প্যানেল (Netlify env) | নিয়ম |
| :--- | :--- | :--- |
| `PRIME_TUBE_FIREBASE_APP_ID` (Variable) | `ANDROID_FIREBASE_APP_ID` | **একই Android App ID**। না মিললে সব `android-*` কল 401 |
| `PRIME_TUBE_FIREBASE_PROJECT_ID` | `FIREBASE_PROJECT_ID` | দুটোই `prime-tube-bd` |
| `PRIME_TUBE_ADMIN_API_BASE_URL` | সাইটের ডোমেইন | `https://primetubedash.netlify.app` (অ্যাপ শুধু এই হোস্ট মানে) |
| `PRIME_TUBE_ADMIN_BRIDGE_ENABLED` = `true` | `ANDROID_INGESTION_ENABLED` = `true` | দুই পাশেই চালু না করলে ব্রিজ বন্ধ |
| (Play Integrity App Check) | `ANDROID_APP_CHECK_REQUIRED` = `true` | নিচের সতর্কতা দেখুন |

বাকি অ্যাপ ভেরিয়েবল: `PRIME_TUBE_FIREBASE_API_KEY`, `PRIME_TUBE_FIREBASE_SENDER_ID`, `PRIME_TUBE_GOOGLE_WEB_CLIENT_ID`।
সাইনিং সিক্রেট: `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`। ঐচ্ছিক ভেরিয়েবল `EXPECTED_CERT_SHA256` সেট করলে রিলিজ সেই সার্টিফিকেটের সাথে না মিললে ফেল করবে।

Firebase Console-এ নিশ্চিত করুন: Google sign-in চালু; Android অ্যাপে রিলিজ কীর SHA-1 ও SHA-256 যোগ করা; App Check চালু।

> ⚠️ **সবচেয়ে বড় অযাচাইকৃত ঝুঁকি:** সার্ভার প্রতিটি অ্যাপ-কলে `X-Firebase-AppCheck` টোকেন বাধ্যতামূলক চায়, আর অ্যাপ **Play Integrity** প্রোভাইডার ব্যবহার করে। GitHub থেকে সাইডলোড করা APK-তে Play Integrity বৈধ টোকেন দেয় কি না আমি যাচাই করিনি (আমার ধারণা, Play-এর বাইরের অ্যাপে এটি ব্যর্থ হতে পারে)। **প্রথমে এটাই ফোনে পরীক্ষা করুন** (খ-৪)। ব্যর্থ হলে App Check enforcement আপাতত বন্ধ রাখুন বা অন্য প্রোভাইডার ঠিক করুন, `ANDROID_APP_CHECK_REQUIRED` তখন `true` রাখবেন না।

## খ. ফোনে পরীক্ষা (আপনি করবেন)

**১. মূল ফিচার** (`github` ও `foss` দুটোতেই)
- [ ] ভিডিও প্লে, রেজোলিউশন বদল, সিক
- [ ] ব্যাকগ্রাউন্ড প্লে (স্ক্রিন বন্ধ করে), PiP
- [ ] SponsorBlock স্কিপ করছে
- [ ] মিউজিক মোড: কিউ, মিনি প্লেয়ার
- [ ] Android TV: নেভিগেশন ও প্লেব্যাক
- [ ] লো-র‍্যাম ফোনে ঠান্ডা স্টার্টআপ (ক্র্যাশ ছাড়া)

**২. ডাউনলোড Pause / Resume / Retry** (এই কাজে কোড বদলেছে, ভালো করে দেখুন)
- [ ] ডাউনলোড চলাকালীন নোটিফিকেশন থেকে Pause → Resume কাজ করে
- [ ] Pause করে অ্যাপ জোর করে বন্ধ করে খুলুন → Resume করলে আগের জায়গা থেকে চলে
- [ ] ডাউনলোডের মাঝে এয়ারপ্লেন মোড অন → অফ → চলতে থাকে বা Retry করা যায়
- [ ] ব্যর্থ ডাউনলোডে Retry চাপলে আবার শুরু হয়
- [ ] **সম্পূর্ণ হওয়া ডাউনলোডের পুরনো নোটিফিকেশন/বোতাম চাপলে ফাইল ও স্ট্যাটাস অক্ষত থাকে** (আবার ডাউনলোড শুরু হয় না)
- [ ] সম্পূর্ণ ফাইল অফলাইনে প্লে হয়

**৩. গোপনীয়তা (সবচেয়ে গুরুত্বপূর্ণ)**
- [ ] ব্রিজ-সক্ষম `github` বিল্ডে opt-in করার **আগে** নেটওয়ার্ক ক্যাপচারে (PCAPdroid বা প্রক্সি) `primetubedash.netlify.app`, `firebaseinstallations.googleapis.com`, `fcmregistrations.googleapis.com`-এ কোনো কল যায় না
- [ ] `foss` বিল্ডে কোনো Google/Firebase হোস্টে কল নেই

**৪. অ্যাডমিন ব্রিজ (শুধু ব্রিজ-সক্ষম `github` রিলিজে)**
- [ ] Settings → Diagnostics-এ Google sign-in হয়
- [ ] **App Check টোকেন মেলে** (সাইন-ইন ও diagnostics অন করার পর প্যানেলের Devices-এ ডিভাইস দেখা যায়)
- [ ] Diagnostics consent অন করলে প্যানেলে ডিভাইস `registered` ও heartbeat আসে
- [ ] প্যানেল থেকে কনফিগ পাবলিশ → অ্যাপ নেয় → প্যানেলে `applied` দেখায়
- [ ] কনফিগের maintenance message-এ `/` ও `"` রেখে পাবলিশ করুন → `applied` হয় (`rejected` নয়)। এই ফাঁকটাই এবার ঠিক করা হয়েছে
- [ ] প্যানেল থেকে পুশ নোটিফিকেশন পাঠান → ফোনে আসে → প্যানেলে `delivered`
- [ ] Consent বন্ধ করলে প্যানেলে ডিভাইস revoke দেখায়, heartbeat থামে
- [ ] প্যানেল থেকে Force logout → অ্যাপে অ্যাডমিন-ফিচার কাজ করা বন্ধ হয় (ফোনে সর্বোচ্চ ~১ ঘণ্টা দেরি হতে পারে)

**৫. OTA আপডেট**
- [ ] প্যানেলের Release Manager-এ রিলিজ নিবন্ধন: URL = রিলিজের `prime-tube-<ver>-github-universal.apk` (শুধু `github.com` বা GitHub-এর `*.githubusercontent.com` হোস্ট চলে), APK SHA-256 = `SHA256SUMS.txt` থেকে ওই ফাইলের মান, সার্টিফিকেট = `CERT_SHA256.txt`
- [ ] পুরনো ভার্সন থেকে OTA দেখায়, ডাউনলোড ও ইনস্টল হয় (সাইনার একই বলে আপডেট হিসেবে বসে)

## গ. GitHub পুশ ও সিক্রেট সেটআপ কমান্ড

আপনার কম্পিউটারে `gh` (GitHub CLI) লগইন করা অবস্থায়। কোনো সিক্রেট ফাইলে বা চ্যাটে লিখবেন না।

```bash
# কোড পুশ
git add -A && git commit -m "Prime Tube: download actions, admin bridge contract, release pipeline"
git push origin main

# সাইনিং সিক্রেট (প্রম্পটে মান বসান; কীস্টোর আপনার আগের ফাইলই, নতুন বানাবেন না)
base64 -w0 release.keystore | gh secret set RELEASE_KEYSTORE_BASE64    # macOS: base64 -i release.keystore | tr -d '\n' | gh secret set RELEASE_KEYSTORE_BASE64
gh secret set STORE_PASSWORD
gh secret set KEY_ALIAS
gh secret set KEY_PASSWORD

# ঐচ্ছিক: সার্টিফিকেট পিন (keytool -list -v -keystore release.keystore থেকে SHA-256 নিন)
gh variable set EXPECTED_CERT_SHA256 --body "<SHA-256>"

# অ্যাডমিন ব্রিজ চালু করতে চাইলে (না করলে বন্ধ থাকে)
gh variable set PRIME_TUBE_ADMIN_BRIDGE_ENABLED --body true
gh variable set PRIME_TUBE_ADMIN_API_BASE_URL --body https://primetubedash.netlify.app
gh variable set PRIME_TUBE_FIREBASE_PROJECT_ID --body prime-tube-bd
gh variable set PRIME_TUBE_FIREBASE_API_KEY
gh variable set PRIME_TUBE_FIREBASE_APP_ID
gh variable set PRIME_TUBE_FIREBASE_SENDER_ID
gh variable set PRIME_TUBE_GOOGLE_WEB_CLIENT_ID

# রিলিজ: ট্যাগ = v + versionName (এখন v3.0.0)
git tag v3.0.0 && git push origin v3.0.0
```

প্যানেলের Netlify env (Dashboard বা `netlify env:set`):

```bash
netlify env:set ANDROID_INGESTION_ENABLED true
netlify env:set ANDROID_APP_CHECK_REQUIRED true     # শুধু খ-৪-এ App Check পাস করার পর
netlify env:set ANDROID_FIREBASE_APP_ID "<একই Android App ID>"
```

প্রথম ট্যাগ-রানেই `release.yml` প্রথমবার চলবে। কোনো যাচাই-স্টেপ ফেল করলে রিলিজ তৈরি হয় না। ট্যাগ মুছে (`git push --delete origin v3.0.0`, `git tag -d v3.0.0`) ঠিক করে আবার দিন।
