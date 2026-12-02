# Phase 4 CI Security Remediation — 2026-11-18

## Finding
The previous `.github/workflows/prime-build.yml` contained literal release keystore password values in workflow YAML. The keystore itself is not present in the supplied source archive, but the credentials must be treated as exposed because the workflow may have been committed and retained in Git history.

## Remediation in this source package
- Removed literal passwords from the workflow.
- Signing material is now supplied only through GitHub Actions Secrets.
- Workflow validates all-or-none signing configuration and validates the decoded keystore alias without printing secrets.
- If signing secrets are absent, CI can still exercise unsigned build compilation, but emits a warning; such artifacts are explicitly not distributable and must not be used for OTA.
- Removed the previous workflow's `sed` mutation that disabled R8/resource shrinking during CI. CI now builds the configured release variants without editing project source.
- Added Admin tests/lint and Android GitHub/FOSS unit-test, lint and assembly jobs.

## Required operator action
1. Rotate the keystore store password and key password using a secure local workstation. Preserve the existing key pair and alias; do not generate a replacement key.
2. Confirm the signing certificate SHA-256 fingerprint is unchanged before and after password rotation.
3. Add `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` as GitHub Actions repository secrets.
4. Inspect old Git history and restrict access as appropriate. Removing a credential from the latest commit does not erase historical copies or logs.
5. Re-run the workflow and verify the uploaded APK signature against the currently installed production certificate before OTA publication.

No private key or password is included in this source package.
