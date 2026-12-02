# PRIME TUBE — Phase 4 Android / Admin Integration

## Product intent
Phase 4 connects the existing Android app to the separate Admin Control Plane without replacing local profiles, changing the package identity, or silently enabling remote control. Each remote operation must be authenticated, app-attested, bounded, consent-aware and acknowledged by the Android client. OTA installation remains user-approved.

## Implemented in source (Increment 1 + this continuation)

### Identity and consent
- Separate named Firebase app for Admin Auth / Installations / App Check, with a matching default Firebase app for FCM manifest-service delivery.
- Explicit Google Credential Manager sign-in using the configured OAuth Web Client ID; local DataStore profiles are not converted into Firebase accounts.
- Settings → Diagnostics exposes account connect/disconnect, diagnostics device-presence consent and a separate Admin push-notification consent.
- Diagnostics consent and push consent are independent. Push token revocation removes the FCM token server-side; diagnostics revocation uses consent epochs and idempotent event IDs.
- Sign-out first attempts to revoke server-side grants while the identity is still available. If the network revocation fails, sign-out is blocked rather than silently leaving stale grants.

### Device registration / heartbeat
- FID-based device registration and heartbeat via WorkManager (15-minute minimum periodic cadence; backend freshness window 30 minutes).
- Firebase ID token and Play Integrity App Check token are required by server endpoints.
- No hardware IDs, watch/search history, precise location, local profile contents, media or crash logs are uploaded by this bridge.

### Remote configuration / command lifecycle
- Authenticated + App Check protected config fetch, device consent check, version cursor, command receipt, 48 KB bound, strict allowlisted schema, mandatory `Subscriptions` and `Library` navigation tabs, config hash verification and last-known-good local snapshot.
- The Android client reports `received` after durable local persistence and retries an unacknowledged receipt. It does **not** claim `applied` until a runtime consumer actually applies the snapshot. `acknowledgeApplied()` is the explicit follow-on hook for that future consumer.
- Local rollback to last-known-good is implemented. Automatic runtime navigation / maintenance / feature-flag application and automatic rollback trigger are not yet wired.

### FCM
- Explicit opt-in, runtime notification permission check, FCM token registration / rotation and server-side token deletion on monotonic-epoch revocation.
- Admin dispatch uses data-only messages so the Android messaging service can render the local notification and then send a delivery receipt. `accepted_by_fcm` remains distinct from client `delivered`.
- The messaging service is declared only in the GitHub flavor; FOSS builds do not bundle Firebase Messaging.

### OTA
- Authenticated + App Check protected OTA manifest check, UID rollout eligibility, package ID / HTTPS host / SHA-256 / signer fingerprint validation.
- Admin OTA manifest is staged locally; it is not auto-downloaded or auto-installed. A user action can start the existing update download workflow.
- Downloaded APK is checked for package ID, payload SHA-256 and equality with the currently installed signing certificate; Admin OTA can additionally require the manifest signer SHA-256. Android's normal package installer confirmation remains required.

## Build configuration
GitHub stable Release bridge builds require these build-time values:
- `PRIME_TUBE_ADMIN_BRIDGE_ENABLED=true`
- `PRIME_TUBE_ADMIN_API_BASE_URL=https://primetubedash.netlify.app`
- `PRIME_TUBE_FIREBASE_API_KEY`
- `PRIME_TUBE_FIREBASE_APP_ID` (Android App ID; never the Web App ID)
- `PRIME_TUBE_FIREBASE_PROJECT_ID`
- `PRIME_TUBE_FIREBASE_SENDER_ID`
- `PRIME_TUBE_GOOGLE_WEB_CLIENT_ID` (OAuth Web Client ID used by Credential Manager)

Server-only Netlify variables:
- `ANDROID_INGESTION_ENABLED=true`
- `ANDROID_APP_CHECK_REQUIRED=true`
- `ANDROID_FIREBASE_APP_ID` (same Android App ID)
- Existing Firebase Admin service-account secret / project configuration
- `FCM_DISPATCH_ENABLED=true` only after FCM service-account and device token checks are complete

Register package `app.primetube` in the existing Firebase project, configure Google Sign-In, add SHA-256 fingerprints for the exact signing certificate, link the Play Integrity API project and configure App Check policy appropriate for the actual distribution channel. GitHub sideloaded builds may not satisfy Play-recognition verdicts; test the selected App Check advanced settings before enforcing production traffic. Restrict the public Firebase API key to the Android package and signing certificates. Never place a service-account JSON, private key or release keystore in the APK or source archive.

## Explicit non-goals / safety
- No automatic ban, logout, destructive action, data deletion or arbitrary code execution from remote config.
- No remote arbitrary shell / script execution.
- No silent OTA installation; no bypass of Android package installer confirmation.
- No diagnostics telemetry unless explicitly opted in.
- No FCM delivery unless separately opted in and Android notifications are permitted.
- FOSS, debug and nightly variants remain excluded from this Admin bridge.

## Verification boundary
Source-level contract tests and Admin Node tests can verify endpoint shape and lifecycle invariants. They do not prove Firebase project configuration, App Check verdicts, FCM delivery, Android compilation, actual device behavior or production deployment. Those remain explicit release gates until executed against the configured project and a physical device.
