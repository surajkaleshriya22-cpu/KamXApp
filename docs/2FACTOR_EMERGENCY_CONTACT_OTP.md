# 2Factor emergency-contact OTP

The customer/partner emergency-contact verification flow sends its OTP through the 2Factor OTP API. It does not use Twilio.

## Render environment variables

Configure these as **server environment secrets** on the KamXApp Render web service. Never add them to Android, browser/Vite variables, GitHub source, or Firestore.

- `TWOFACTOR_API_KEY`: the API key issued for the 2Factor account.
- `TWOFACTOR_EMERGENCY_CONTACT_TEMPLATE`: the exact approved 2Factor/DLT template name for this emergency-contact OTP message. The template must contain one variable slot for the six-digit code (`var1`).
- `EMERGENCY_CONTACT_OTP_PEPPER`: a separate random secret of at least 32 characters, used only to HMAC OTPs at rest. Do not reuse the 2Factor API key.

After setting or changing these variables, redeploy the Render service.

## Provider request

The server calls `POST https://2factor.in/API/V1/OTP/SEND` with the `X-API-Key` header and JSON body containing `to`, `template_name`, and `var1`. The server accepts the send only when the provider returns a successful HTTP response and `status: "sent"`.

The six-digit OTP is generated and verified by KamXApp. It expires after five minutes, is stored only as an HMAC hash, and is protected by the existing resend/hourly limits and five-attempt limit. The 2Factor session ID is stored for operational correlation only; it is not treated as proof that the handset received the SMS.

## Go-live checks

1. Confirm with 2Factor support that this account/API key uses the documented `/API/V1/OTP/SEND` contract and that the API key is enabled for OTP.
2. Register/approve the exact message template and DLT details with 2Factor before sending real customer messages.
3. Add the three Render secrets above and redeploy.
4. Test an authorized emergency-contact number end-to-end: send, receive, verify correct code, reject incorrect code, expiry, resend cooldown, and provider failure.
5. Treat an API `sent` response as provider acceptance, not proof of handset delivery.

A missing key, template, or OTP pepper keeps the endpoint disabled and returns a configuration error. A provider error marks the challenge as failed, so the contact cannot be verified using an unsent OTP.
