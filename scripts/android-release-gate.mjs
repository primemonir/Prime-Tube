#!/usr/bin/env node
// Android release gate. Runs in the ANDROID repository (no Node dependencies).
// Verifies app identity, release hardening, backup scope, network policy and CI signing wiring.
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';

const root = process.cwd();
const checks = [];
function check(name, passed, detail = '') { checks.push({ name, passed: Boolean(passed), detail }); }
async function read(path) { try { return await readFile(join(root, path), 'utf8'); } catch { return ''; } }

const [androidBuild, androidManifest, backupRules, dataExtractionRules, androidWorkflow, networkSecurityConfig] = await Promise.all([
  read('app/build.gradle.kts'), read('app/src/main/AndroidManifest.xml'),
  read('app/src/main/res/xml/backup_rules.xml'), read('app/src/main/res/xml/data_extraction_rules.xml'),
  read('.github/workflows/prime-build.yml'), read('app/src/main/res/xml/network_security_config.xml'),
]);
check('Android sources are present', Boolean(androidBuild && androidManifest));
check('Android application identity is preserved', androidBuild.includes('applicationId = "app.primetube"') && androidBuild.includes('namespace = "io.github.aedev.flow"'));
check('Android release disables debugging and enables R8/resource shrinking', /release\s*\{[\s\S]*?isDebuggable = false[\s\S]*?isMinifyEnabled = true[\s\S]*?isShrinkResources = true/.test(androidBuild));
check('Android legacy backup remains explicit allowlist-only', androidManifest.includes('android:allowBackup="true"') && backupRules.includes('<full-backup-content>') && !backupRules.includes('path="."'));
const cloudBackup = dataExtractionRules.match(/<cloud-backup>([\s\S]*?)<\/cloud-backup>/)?.[1] ?? '';
const deviceTransfer = dataExtractionRules.match(/<device-transfer>([\s\S]*?)<\/device-transfer>/)?.[1] ?? '';
const backupIncludes = [...cloudBackup, ...deviceTransfer].join('');
check('Android 12+ cloud and device backup use explicit non-root allowlists', Boolean(cloudBackup && deviceTransfer) && !backupIncludes.includes('path="."') && !/<include[^>]+path="(?:shared_prefs|databases|files)"/.test(backupIncludes));
check('Android cleartext exception is documented for DLNA/local streaming', androidManifest.includes('android:usesCleartextTraffic="true"') && networkSecurityConfig.includes('DLNA'));
check('Android network security config keeps sensitive hosts HTTPS-only and trusts system CAs only', androidManifest.includes('android:networkSecurityConfig="@xml/network_security_config"') && /<domain-config cleartextTrafficPermitted="false">/.test(networkSecurityConfig) && networkSecurityConfig.includes('primetubedash.netlify.app') && !networkSecurityConfig.includes('src="user"'));
check('Android CI consumes signing secrets, not literal passwords', ['RELEASE_KEYSTORE_BASE64', 'STORE_PASSWORD', 'KEY_ALIAS', 'KEY_PASSWORD'].every(name => androidWorkflow.includes(`secrets.${name}`)));

for (const item of checks) process.stdout.write(`${item.passed ? 'PASS' : 'FAIL'}  ${item.name}\n`);
const failed = checks.filter(item => !item.passed);
if (failed.length) { process.stderr.write(`Android release gate failed: ${failed.length}/${checks.length} checks.\n`); process.exit(1); }
process.stdout.write(`Android release gate passed: ${checks.length} checks.\n`);
