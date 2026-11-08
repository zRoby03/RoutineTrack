<p align="center">
  <img src="app/src/main/res/drawable-nodpi/icon_light.png" width="112" alt="RoutineTrack app icon">
</p>

# RoutineTrack

RoutineTrack is an Android app for creating habits, recording progress and checking statistics. It works locally with Room and can synchronize data through a Flask backend.

[![CI](https://github.com/zRoby03/RoutineTrack/actions/workflows/ci.yml/badge.svg)](https://github.com/zRoby03/RoutineTrack/actions/workflows/ci.yml)
[![Android](https://img.shields.io/badge/Android-26%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)

## Main features

- Boolean and numeric habits with custom frequency and targets.
- Daily progress, streaks, calendar and statistics.
- Local storage with Room and reactive state with Flow.
- Reminders through Android notifications.
- Manual synchronization with a TiDB/MySQL database.
- Light and dark themes.

## Stack

- Kotlin, Jetpack Compose and Material 3.
- ViewModel, coroutines, Flow and StateFlow.
- Room, Retrofit, Moshi and OkHttp.
- Python, Flask, Gunicorn and PyMySQL.

## Architecture

```mermaid
flowchart LR
    UI[Compose UI] --> VM[ViewModel]
    VM --> REPO[Repository]
    REPO --> ROOM[(Room)]
    REPO --> API[Retrofit]
    API --> BACKEND[Flask API]
    BACKEND --> DB[(TiDB)]
    ROOM --> VM
    VM --> UI
```

The project follows an MVVM structure. Room is the local source of data; the backend receives pending changes and returns the synchronized state.

## Requirements

- Android Studio, Android SDK 36 and JDK 17.
- Python 3.11 or newer.
- A TiDB or MySQL-compatible database.

## Backend setup

```bash
cd backend_tidb
python -m venv .venv
pip install -r requirements.txt
```

Copy `.env.example` to `.env`, fill in the database settings and generate `APP_SECRET_KEY`:

```bash
python -c "import secrets; print(secrets.token_urlsafe(48))"
```

Then start the API:

```bash
python app.py
```

The default port is `5000`. The root `render.yaml` can be used to deploy the backend on Render. Set `TIDB_SSL_CA` to a readable CA certificate path. On Render, add the certificate as the Secret File `tidb-ca.pem`; it is mounted at `/etc/secrets/tidb-ca.pem`. The backend refuses database connections when certificate and hostname verification cannot be enabled.

Render uses `/ready` as its health check. This endpoint performs a real `SELECT 1` against TiDB; `/health` only checks that the API process is running.

## Android setup

Pass the HTTPS API URL as a Gradle property:

```bash
./gradlew :app:assembleDebug -PROUTINETRACK_API_BASE_URL=https://api.example.com/
```

On Windows use `gradlew.bat`. You can also save the property in your user-level Gradle configuration, outside this repository.

## Checks

```bash
pip install -r backend_tidb/requirements-dev.txt
pytest -q
python -m compileall -q backend_tidb app.py
ruff check backend_tidb app.py
bandit -q -r backend_tidb -x backend_tidb/test_auth_tokens.py
pip-audit -r backend_tidb/requirements.txt
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The same checks run on GitHub Actions.

## Security safeguards

- Login attempts are limited by hashed email and IP identifiers; thresholds and lock duration are configurable through the `LOGIN_*` environment variables.
- Every synchronization request is authenticated and remote records are checked against the current user before updates are applied.
- Session tokens are encrypted with AES-GCM using a non-exportable Android Keystore key. Tokens are excluded from Room and Android backups.
- Room schema versions 4 and 5 are exported, and migration `4 -> 5` preserves user data while removing the old plaintext token column.
- Android rejects cleartext HTTP traffic, while the backend requires TLS certificate and hostname verification for TiDB.

## Notes

- Synchronization is currently manual.
- Conflicts use a timestamp-based last-write-wins rule.
- WorkManager integration exists but is not scheduled automatically.
- Security problems should be reported as described in [SECURITY.md](SECURITY.md).

## License

No open-source license has been selected yet.
