# Security

- No API key, token or server credential is bundled with this app or
  this repository. Each user supplies their own free Gemini (or other
  provider) API key.
- Keys are stored only on the user's phone, encrypted with an Android
  Keystore AES-GCM key, in the app's private database.
  `android:allowBackup="false"` and cleartext traffic is disabled.
- Text leaves the phone only when the user ends it with a known
  `@command`, and only to the provider the user configured, over HTTPS.
- Password, OTP and payment fields are ignored by the Accessibility
  service. There is no analytics, advertising or tracking code.

If you find a security issue, please open an issue on GitHub
(https://github.com/V1HN) without including any real API key.
