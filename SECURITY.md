# Security

Do not report security problems in a public issue. Use GitHub's private vulnerability reporting feature and include clear reproduction steps.

Never include passwords, access tokens, database contents or certificates in a report.

Only the latest version on `main` is supported.

For deployments:

- keep `.env`, `APP_SECRET_KEY` and database credentials outside Git;
- expose the API only through HTTPS and keep Android cleartext traffic disabled;
- provide the TiDB CA as a file and set its path through `TIDB_SSL_CA`; never disable certificate or hostname verification;
- keep Render's health check on `/ready`, which verifies the TiDB connection;
- keep login rate limiting enabled and review the `LOGIN_*` thresholds for the expected traffic;
- rotate any exposed credential immediately;
- give the database user only the permissions it needs.

The Android client stores session tokens with AES-GCM and Android Keystore. Room migrations must remain explicit and covered by tests; destructive migration fallback is not allowed.
