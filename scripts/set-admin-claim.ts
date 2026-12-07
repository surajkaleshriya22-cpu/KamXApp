// Keep this provisioning script independently runnable and auditable; the workflow re-runs it only for the exact verified admin email.\nimport { cert, deleteApp, getApps, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';

const expectedProjectId = 'quickfix-india';
const authorizedEmails = (process.env.QUICKFIX_ADMIN_ALLOWED_EMAILS || '')
  .split(',')
  .map(email => email.trim().toLowerCase())
  .filter(Boolean);

if (authorizedEmails.length !== 1) {
  throw new Error('QUICKFIX_ADMIN_ALLOWED_EMAILS must contain exactly one explicitly authorized email.');
}
const rawServiceAccount = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;

if (!rawServiceAccount) throw new Error('FIREBASE_SERVICE_ACCOUNT_JSON is required.');
if (getApps().length) throw new Error('Unexpected pre-initialized Firebase Admin app.');

const serviceAccount = JSON.parse(rawServiceAccount);
if (serviceAccount.project_id !== expectedProjectId) {
  throw new Error(`Wrong Firebase project. Expected ${expectedProjectId}; received ${serviceAccount.project_id || 'unknown'}.`);
}

const app = initializeApp({ credential: cert(serviceAccount), projectId: expectedProjectId });
try {
  const auth = getAuth(app);
  const authorizedEmail = authorizedEmails[0];
  const user = await auth.getUserByEmail(authorizedEmail);
  const email = user.email?.trim().toLowerCase();

  if (!email || !user.emailVerified || email !== authorizedEmail) {
    throw new Error('Refusing to grant admin: the explicitly authorized Firebase account must have this exact verified email address.');
  }

  const existingClaims = user.customClaims || {};
  await auth.setCustomUserClaims(user.uid, { ...existingClaims, admin: true });

  const verifiedUser = await auth.getUser(user.uid);
  const verifiedEmail = verifiedUser.email?.trim().toLowerCase();
  if (
    verifiedUser.customClaims?.admin !== true ||
    !verifiedUser.emailVerified ||
    verifiedEmail !== authorizedEmail
  ) {
    throw new Error('Custom claim or authorized account verification failed.');
  }

  console.log(`Admin custom claim successfully set and verified for ${authorizedEmail} in project quickfix-india.`);
} finally {
  await deleteApp(app);
}
