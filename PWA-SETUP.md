# KamXApp PWA setup (staging)

This repository contains the existing React/Vite KamXApp customer, Channel Partner and Admin interfaces with installable Progressive Web App support.

## PWA files
- `public/manifest.webmanifest` — install metadata and app icons.
- `public/sw.js` — conservative same-origin app-shell caching; `/api/*` and cross-origin requests are never cached.
- `public/icons/` — 192px and 512px install icons.
- `src/main.tsx` — registers the service worker in production builds.
- `render.yaml` — starter Render web-service configuration for the existing Express API + Vite static build.

## Hosting setup
1. Connect the existing application repository to Render.
2. Deploy the `main` branch using the configured KamXApp web service.
3. Set required environment variables in Render. Never commit `.env` files, service-account JSON, payment secrets or webhook secrets.

## Important staging limitations
- Review the current Firestore rules before deployment; Firebase-backed live workflows depend on the configured role-scoped rules and trusted backend functions.
- `/api/webhooks/payout-confirmation` intentionally returns HTTP 503 and does not settle payouts until a verified provider integration exists. Do not advertise automated payouts as live.
- Keep the existing Firebase project configuration unchanged during this branding-only update. A Firebase project migration is a separate backend migration and must not be attempted by changing display names or package metadata.
- The Android `google-services.json` must match package `com.kamxapp.app` and the configured Firebase project.
- This is a PWA staging build, not a production launch certification. Test authentication, bookings, data permissions, maps, offline behavior and mobile installation before public launch.
