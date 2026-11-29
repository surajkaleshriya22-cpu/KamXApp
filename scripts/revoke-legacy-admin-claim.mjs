import fs from 'node:fs';
import { cert, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';

const serviceAccountPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
const targetEmail = 'ops.admin@quickfix.in';
const apply = process.argv.includes('--apply');

if (!serviceAccountPath) {
  throw new Error('Set GOOGLE_APPLICATION_CREDENTIALS to a local Firebase service-account JSON file.');
}

const serviceAccount = JSON.parse(fs.readFileSync(serviceAccountPath, 'utf8'));
const app = initializeApp({ credential: cert(serviceAccount) });
const adminAuth = getAuth(app);

let pageToken;
let matched = 0;
let changed = 0;

do {
  const page = await adminAuth.listUsers(1000, pageToken);
  for (const user of page.users) {
    if (user.email?.trim().toLowerCase() !== targetEmail) continue;
    matched += 1;

    if (user.customClaims?.admin !== true) {
      console.log(`No admin:true claim found for ${targetEmail} (UID: ${user.uid}). No change needed.`);
      continue;
    }

    console.log(`Found legacy admin claim for ${targetEmail} (UID: ${user.uid}).`);
    if (!apply) {
      console.log('DRY RUN: no changes made. Re-run with --apply to remove only the admin claim.');
      continue;
    }

    const claims = { ...(user.customClaims ?? {}) };
    delete claims.admin;
    await adminAuth.setCustomUserClaims(user.uid, claims);
    await adminAuth.revokeRefreshTokens(user.uid);
    changed += 1;
    console.log('Removed admin claim and revoked refresh tokens. Other custom claims were preserved.');
  }
  pageToken = page.pageToken;
} while (pageToken);

if (matched === 0) {
  console.log(`No Firebase Authentication user found with email ${targetEmail}.`);
} else if (apply) {
  console.log(`Completed. Legacy accounts changed: ${changed}.`);
} else {
  console.log('Dry run completed. No Firebase accounts were changed.');
}
