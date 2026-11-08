from __future__ import annotations

import hashlib
import hmac
import os
import re
import time
import uuid
from pathlib import Path
from typing import Any

import pymysql
from dotenv import load_dotenv
from flask import Flask, jsonify, request
from flask_cors import CORS
from itsdangerous import BadSignature, SignatureExpired, URLSafeTimedSerializer
from werkzeug.security import check_password_hash, generate_password_hash

BASE_DIR = Path(__file__).resolve().parent
SCHEMA_PATH = BASE_DIR / "schema.sql"

load_dotenv(BASE_DIR / ".env")

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = int(os.getenv("MAX_REQUEST_BYTES", "1048576"))

APP_SECRET_KEY = os.getenv("APP_SECRET_KEY")
if not APP_SECRET_KEY:
    raise RuntimeError("APP_SECRET_KEY is required. Set it in the environment before starting the API.")

# Public serializer namespace, not a password or signing secret.
TOKEN_SALT = "routinetrack-auth-v1"  # nosec B105
TOKEN_MAX_AGE_SECONDS = int(os.getenv("TOKEN_MAX_AGE_SECONDS", "2592000"))
LOGIN_MAX_ATTEMPTS = int(os.getenv("LOGIN_MAX_ATTEMPTS", "5"))
LOGIN_IP_MAX_ATTEMPTS = int(os.getenv("LOGIN_IP_MAX_ATTEMPTS", "25"))
LOGIN_WINDOW_MS = int(os.getenv("LOGIN_WINDOW_SECONDS", "900")) * 1000
LOGIN_BLOCK_MS = int(os.getenv("LOGIN_BLOCK_SECONDS", "900")) * 1000

cors_origins = [origin.strip() for origin in os.getenv("CORS_ORIGINS", "").split(",") if origin.strip()]
if cors_origins:
    CORS(app, resources={r"/*": {"origins": cors_origins}})


@app.after_request
def add_security_headers(response):
    response.headers.setdefault("Cache-Control", "no-store")
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "no-referrer")
    return response


def now_ms() -> int:
    return int(time.time() * 1000)


def normalize_email(value: str | None) -> str:
    return (value or "").strip().lower()


def json_body() -> dict[str, Any]:
    data = request.get_json(silent=True)
    return data if isinstance(data, dict) else {}


def token_serializer() -> URLSafeTimedSerializer:
    return URLSafeTimedSerializer(APP_SECRET_KEY, salt=TOKEN_SALT)


def issue_token(user_id: str) -> str:
    return token_serializer().dumps({"user_id": user_id})


def authorize_user(expected_user_id: str):
    authorization = request.headers.get("Authorization", "")
    scheme, _, token = authorization.partition(" ")
    if scheme.lower() != "bearer" or not token:
        return jsonify({"error": "authentication required"}), 401

    try:
        payload = token_serializer().loads(token, max_age=TOKEN_MAX_AGE_SECONDS)
    except SignatureExpired:
        return jsonify({"error": "session expired"}), 401
    except BadSignature:
        return jsonify({"error": "invalid session"}), 401

    if payload.get("user_id") != expected_user_id:
        return jsonify({"error": "forbidden"}), 403
    return None


def connection(database: str | None = None) -> pymysql.connections.Connection:
    ssl_ca = tidb_ssl_ca_path()
    kwargs: dict[str, Any] = {
        "host": os.environ["TIDB_HOST"],
        "port": int(os.getenv("TIDB_PORT", "4000")),
        "user": os.environ["TIDB_USER"],
        "password": os.environ["TIDB_PASSWORD"],
        "charset": "utf8mb4",
        "cursorclass": pymysql.cursors.DictCursor,
        "autocommit": False,
        "ssl_ca": ssl_ca,
        "ssl_verify_cert": True,
        "ssl_verify_identity": True,
    }
    if database != "":
        kwargs["database"] = database if database is not None else os.getenv("TIDB_DATABASE", "RoutineTrack")
    return pymysql.connect(**kwargs)


def configured_database_name() -> str:
    name = os.getenv("TIDB_DATABASE", "RoutineTrack")
    if not re.fullmatch(r"[A-Za-z0-9_]+", name):
        raise RuntimeError("TIDB_DATABASE may contain only letters, numbers, and underscores.")
    return name


def tidb_ssl_ca_path() -> str:
    ssl_ca = os.getenv("TIDB_SSL_CA")
    ssl_ca_content = os.getenv("TIDB_SSL_CA_CONTENT")
    if ssl_ca:
        cert_path = Path(ssl_ca).expanduser().resolve()
        if not cert_path.is_file():
            raise RuntimeError("TIDB_SSL_CA does not point to a readable CA certificate.")
        return str(cert_path)

    if ssl_ca_content:
        pem_content = ssl_ca_content.replace("\\n", "\n").strip()
        if "-----BEGIN CERTIFICATE-----" not in pem_content or "-----END CERTIFICATE-----" not in pem_content:
            raise RuntimeError("TIDB_SSL_CA_CONTENT must contain a PEM CA certificate.")
        cert_path = BASE_DIR / "tidb_ca_runtime.pem"
        cert_path.write_text(f"{pem_content}\n", encoding="utf-8")
        return str(cert_path)

    raise RuntimeError(
        "TLS is required for TiDB. Set TIDB_SSL_CA or TIDB_SSL_CA_CONTENT before starting the API."
    )


def login_identifier_hash(scope: str, value: str) -> str:
    message = f"{scope}:{value.strip().lower()}".encode("utf-8")
    return hmac.new(APP_SECRET_KEY.encode("utf-8"), message, hashlib.sha256).hexdigest()


def login_limit_keys(email: str) -> list[tuple[str, int]]:
    forwarded_for = request.headers.get("X-Forwarded-For", "")
    client_ip = forwarded_for.split(",", maxsplit=1)[0].strip() or request.remote_addr or "unknown"
    return [
        (login_identifier_hash("email", email), LOGIN_MAX_ATTEMPTS),
        (login_identifier_hash("ip", client_ip[:255]), LOGIN_IP_MAX_ATTEMPTS),
    ]


def login_retry_after(cursor, keys: list[tuple[str, int]], timestamp: int) -> int:
    retry_after_ms = 0
    for key_hash, _ in keys:
        cursor.execute(
            "SELECT attempt_count, window_started_at, blocked_until FROM login_attempts "
            "WHERE key_hash = %s FOR UPDATE",
            (key_hash,),
        )
        row = cursor.fetchone()
        if row is None:
            continue
        blocked_until = int(row["blocked_until"] or 0)
        if blocked_until > timestamp:
            retry_after_ms = max(retry_after_ms, blocked_until - timestamp)
        elif timestamp - int(row["window_started_at"]) >= LOGIN_WINDOW_MS:
            cursor.execute(
                "UPDATE login_attempts SET attempt_count = 0, window_started_at = %s, "
                "blocked_until = 0, updated_at = %s WHERE key_hash = %s",
                (timestamp, timestamp, key_hash),
            )
    return max(0, (retry_after_ms + 999) // 1000)


def record_failed_login(cursor, keys: list[tuple[str, int]], timestamp: int) -> None:
    for key_hash, max_attempts in keys:
        cursor.execute(
            "SELECT attempt_count, window_started_at FROM login_attempts WHERE key_hash = %s FOR UPDATE",
            (key_hash,),
        )
        row = cursor.fetchone()
        if row is None or timestamp - int(row["window_started_at"]) >= LOGIN_WINDOW_MS:
            attempts = 1
            window_started_at = timestamp
        else:
            attempts = int(row["attempt_count"]) + 1
            window_started_at = int(row["window_started_at"])
        blocked_until = timestamp + LOGIN_BLOCK_MS if attempts >= max_attempts else 0
        cursor.execute(
            """
            INSERT INTO login_attempts(
                key_hash, attempt_count, window_started_at, blocked_until, updated_at
            ) VALUES (%s, %s, %s, %s, %s)
            ON DUPLICATE KEY UPDATE
                attempt_count = VALUES(attempt_count),
                window_started_at = VALUES(window_started_at),
                blocked_until = VALUES(blocked_until),
                updated_at = VALUES(updated_at)
            """,
            (key_hash, attempts, window_started_at, blocked_until, timestamp),
        )


def clear_login_attempts(cursor, keys: list[tuple[str, int]]) -> None:
    cursor.executemany("DELETE FROM login_attempts WHERE key_hash = %s", [(key_hash,) for key_hash, _ in keys])


class SyncOwnershipError(Exception):
    pass


class SyncValidationError(Exception):
    pass


def init_schema() -> None:
    statements = [
        statement.strip()
        for statement in SCHEMA_PATH.read_text(encoding="utf-8").split(";")
        if statement.strip()
    ]
    database_name = configured_database_name()
    with connection(database="") as db:
        with db.cursor() as cursor:
            cursor.execute(f"CREATE DATABASE IF NOT EXISTS `{database_name}`")
        db.commit()

    with connection(database=database_name) as db:
        with db.cursor() as cursor:
            for statement in statements:
                cursor.execute(statement)
            ensure_column(cursor, "habits", "start_date", "VARCHAR(16)")
            ensure_column(cursor, "habits", "end_date", "VARCHAR(16)")
        db.commit()


def ensure_column(cursor: pymysql.cursors.DictCursor, table: str, column: str, definition: str) -> None:
    cursor.execute(f"SHOW COLUMNS FROM {table} LIKE %s", (column,))
    if cursor.fetchone() is None:
        cursor.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")


def habit_to_dto(row: dict[str, Any], local_ids: dict[str, int] | None = None) -> dict[str, Any]:
    return {
        "localId": (local_ids or {}).get(row["id"]),
        "remoteId": row["id"],
        "userId": row["user_id"],
        "title": row["title"],
        "description": row.get("description"),
        "emoji": row.get("emoji"),
        "color": row.get("color"),
        "targetValue": int(row.get("target_value") or 1),
        "unit": row.get("unit"),
        "activeDays": row.get("active_days"),
        "reminderTime": row.get("reminder_time"),
        "startDate": row.get("start_date"),
        "endDate": row.get("end_date"),
        "createdAt": int(row["created_at"]),
        "updatedAt": int(row["updated_at"]),
        "isDeleted": bool(row["is_deleted"]),
    }


def completion_to_dto(
    row: dict[str, Any],
    local_ids: dict[str, int] | None = None,
    habit_local_ids: dict[str, int] | None = None,
) -> dict[str, Any]:
    return {
        "localId": (local_ids or {}).get(row["id"]),
        "remoteId": row["id"],
        "userId": row["user_id"],
        "habitLocalId": (habit_local_ids or {}).get(row["habit_id"]),
        "habitRemoteId": row["habit_id"],
        "date": row["date"],
        "value": int(row.get("value") or 0),
        "isCompleted": bool(row["is_completed"]),
        "createdAt": int(row["created_at"]),
        "updatedAt": int(row["updated_at"]),
        "isDeleted": bool(row["is_deleted"]),
    }



@app.get("/health")
def health():
    return jsonify({"status": "ok"})


@app.get("/ready")
def readiness():
    try:
        with connection() as db:
            with db.cursor() as cursor:
                cursor.execute("SELECT 1")
    except (KeyError, OSError, RuntimeError, ValueError, pymysql.MySQLError):
        return jsonify({"status": "unavailable", "database": "unavailable"}), 503
    return jsonify({"status": "ok", "database": "ok"})


@app.get("/")
def index():
    return jsonify(
        {
            "name": "RoutineTrack API",
            "status": "ok",
            "endpoints": [
                "/health",
                "/ready",
                "/auth/register",
                "/auth/login",
                "/sync/<user_id>",
            ],
        }
    )


@app.post("/auth/register")
def register():
    data = json_body()
    email = normalize_email(data.get("email"))
    password = data.get("password") or ""
    display_name = data.get("displayName")
    if not email or not password:
        return jsonify({"error": "email and password are required"}), 400
    if "@" not in email or len(email) > 255:
        return jsonify({"error": "invalid email"}), 400
    if len(password) < 8:
        return jsonify({"error": "password must contain at least 8 characters"}), 400
    if display_name is not None:
        display_name = str(display_name).strip() or None
        if display_name and len(display_name) > 255:
            return jsonify({"error": "display name is too long"}), 400

    user_id = uuid.uuid4().hex
    timestamp = now_ms()
    try:
        with connection() as db:
            with db.cursor() as cursor:
                cursor.execute(
                    """
                    INSERT INTO users(
                        id, email, display_name, password_hash, auth_provider, created_at, updated_at
                    ) VALUES (%s, %s, %s, %s, 'email', %s, %s)
                    """,
                    (user_id, email, display_name, generate_password_hash(password), timestamp, timestamp),
                )
            db.commit()
    except pymysql.err.IntegrityError:
        return jsonify({"error": "email already registered"}), 409

    return jsonify(
        {
            "userId": user_id,
            "email": email,
            "displayName": display_name,
            "token": issue_token(user_id),
        }
    ), 201


@app.post("/auth/login")
def login():
    data = json_body()
    email = normalize_email(data.get("email"))
    password = data.get("password") or ""
    if not email or not password:
        return jsonify({"error": "email and password are required"}), 400

    timestamp = now_ms()
    keys = login_limit_keys(email)
    with connection() as db:
        try:
            with db.cursor() as cursor:
                retry_after = login_retry_after(cursor, keys, timestamp)
                if retry_after > 0:
                    db.commit()
                    response = jsonify({"error": "too many login attempts; try again later"})
                    response.headers["Retry-After"] = str(retry_after)
                    return response, 429

                cursor.execute("SELECT * FROM users WHERE email = %s", (email,))
                user = cursor.fetchone()
                password_matches = bool(
                    user
                    and user.get("password_hash")
                    and check_password_hash(user["password_hash"], password)
                )
                if not password_matches:
                    record_failed_login(cursor, keys, timestamp)
                    db.commit()
                    return jsonify({"error": "invalid credentials"}), 401

                clear_login_attempts(cursor, keys)
            db.commit()
        except Exception:
            db.rollback()
            raise

    return jsonify(
        {
            "userId": user["id"],
            "email": user["email"],
            "displayName": user.get("display_name"),
            "token": issue_token(user["id"]),
        }
    )



@app.get("/sync/<user_id>")
def get_sync_data(user_id: str):
    auth_error = authorize_user(user_id)
    if auth_error:
        return auth_error

    with connection() as db:
        with db.cursor() as cursor:
            cursor.execute("SELECT * FROM habits WHERE user_id = %s", (user_id,))
            habits = cursor.fetchall()
            cursor.execute("SELECT * FROM habit_completions WHERE user_id = %s", (user_id,))
            completions = cursor.fetchall()
            cursor.execute("SELECT last_sync FROM sync_state WHERE user_id = %s", (user_id,))
            sync_row = cursor.fetchone()
    return jsonify(
        {
            "habits": [habit_to_dto(row) for row in habits],
            "completions": [completion_to_dto(row) for row in completions],
            "lastSync": int(sync_row["last_sync"]) if sync_row else 0,
        }
    )


@app.post("/sync/<user_id>")
def sync_data(user_id: str):
    auth_error = authorize_user(user_id)
    if auth_error:
        return auth_error

    data = json_body()
    habits_payload = data.get("habits", [])
    completions_payload = data.get("completions", [])
    if not isinstance(habits_payload, list) or not isinstance(completions_payload, list):
        return jsonify({"error": "habits and completions must be arrays"}), 400
    if any(not isinstance(item, dict) for item in [*habits_payload, *completions_payload]):
        return jsonify({"error": "sync entries must be objects"}), 400

    habit_local_ids: dict[str, int] = {}
    completion_local_ids: dict[str, int] = {}
    local_habit_to_remote: dict[int, str] = {}
    prepared_habits: list[tuple[dict[str, Any], str]] = []
    prepared_completions: list[tuple[dict[str, Any], str, str]] = []

    timestamp = now_ms()
    for habit in habits_payload:
        remote_id = habit.get("remoteId") or uuid.uuid4().hex
        prepared_habits.append((habit, remote_id))
        local_id = habit.get("localId")
        if local_id is not None:
            habit_local_ids[remote_id] = local_id
            local_habit_to_remote[local_id] = remote_id

    for completion in completions_payload:
        remote_id = completion.get("remoteId") or uuid.uuid4().hex
        habit_remote_id = completion.get("habitRemoteId")
        habit_local_id = completion.get("habitLocalId")
        if not habit_remote_id and habit_local_id is not None:
            habit_remote_id = local_habit_to_remote.get(habit_local_id)
        if not habit_remote_id:
            return jsonify({"error": "every completion must reference a habit"}), 400
        prepared_completions.append((completion, remote_id, habit_remote_id))
        local_id = completion.get("localId")
        if local_id is not None:
            completion_local_ids[remote_id] = local_id

    try:
        with connection() as db:
            try:
                with db.cursor() as cursor:
                    existing_habits: dict[str, dict[str, Any] | None] = {}
                    for _, remote_id in prepared_habits:
                        cursor.execute(
                            "SELECT user_id, updated_at FROM habits WHERE id = %s FOR UPDATE",
                            (remote_id,),
                        )
                        existing = cursor.fetchone()
                        if existing and existing["user_id"] != user_id:
                            raise SyncOwnershipError
                        existing_habits[remote_id] = existing

                    incoming_habit_ids = {remote_id for _, remote_id in prepared_habits}
                    existing_completions: dict[str, dict[str, Any] | None] = {}
                    for _, remote_id, habit_remote_id in prepared_completions:
                        cursor.execute(
                            "SELECT user_id, updated_at FROM habit_completions WHERE id = %s FOR UPDATE",
                            (remote_id,),
                        )
                        existing = cursor.fetchone()
                        if existing and existing["user_id"] != user_id:
                            raise SyncOwnershipError
                        existing_completions[remote_id] = existing

                        if habit_remote_id not in incoming_habit_ids:
                            cursor.execute(
                                "SELECT id FROM habits WHERE id = %s AND user_id = %s FOR UPDATE",
                                (habit_remote_id, user_id),
                            )
                            if cursor.fetchone() is None:
                                raise SyncValidationError

                    for habit, remote_id in prepared_habits:
                        existing = existing_habits[remote_id]
                        incoming_updated_at = int(habit.get("updatedAt") or timestamp)
                        if existing and int(existing["updated_at"]) > incoming_updated_at:
                            continue

                        cursor.execute(
                            """
                            INSERT INTO habits(
                                id, user_id, title, description, emoji, color, target_value, unit,
                                active_days, reminder_time, start_date, end_date, created_at, updated_at, is_deleted
                            ) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                            ON DUPLICATE KEY UPDATE
                                title = VALUES(title),
                                description = VALUES(description),
                                emoji = VALUES(emoji),
                                color = VALUES(color),
                                target_value = VALUES(target_value),
                                unit = VALUES(unit),
                                active_days = VALUES(active_days),
                                reminder_time = VALUES(reminder_time),
                                start_date = VALUES(start_date),
                                end_date = VALUES(end_date),
                                updated_at = VALUES(updated_at),
                                is_deleted = VALUES(is_deleted)
                            """,
                            (
                                remote_id,
                                user_id,
                                habit.get("title"),
                                habit.get("description"),
                                habit.get("emoji"),
                                habit.get("color"),
                                int(habit.get("targetValue") or 1),
                                habit.get("unit"),
                                habit.get("activeDays"),
                                habit.get("reminderTime"),
                                habit.get("startDate"),
                                habit.get("endDate"),
                                int(habit.get("createdAt") or timestamp),
                                incoming_updated_at,
                                bool(habit.get("isDeleted", False)),
                            ),
                        )

                    for completion, remote_id, habit_remote_id in prepared_completions:
                        existing = existing_completions[remote_id]
                        incoming_updated_at = int(completion.get("updatedAt") or timestamp)
                        if existing and int(existing["updated_at"]) > incoming_updated_at:
                            continue

                        cursor.execute(
                            """
                            INSERT INTO habit_completions(
                                id, user_id, habit_id, date, value, is_completed,
                                created_at, updated_at, is_deleted
                            ) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                            ON DUPLICATE KEY UPDATE
                                value = VALUES(value),
                                is_completed = VALUES(is_completed),
                                updated_at = VALUES(updated_at),
                                is_deleted = VALUES(is_deleted)
                            """,
                            (
                                remote_id,
                                user_id,
                                habit_remote_id,
                                completion.get("date"),
                                int(completion.get("value") or 0),
                                bool(completion.get("isCompleted", False)),
                                int(completion.get("createdAt") or timestamp),
                                incoming_updated_at,
                                bool(completion.get("isDeleted", False)),
                            ),
                        )

                    cursor.execute(
                        """
                        INSERT INTO sync_state(user_id, last_sync) VALUES (%s, %s)
                        ON DUPLICATE KEY UPDATE last_sync = VALUES(last_sync)
                        """,
                        (user_id, timestamp),
                    )
                    cursor.execute("SELECT * FROM habits WHERE user_id = %s", (user_id,))
                    habits = cursor.fetchall()
                    cursor.execute("SELECT * FROM habit_completions WHERE user_id = %s", (user_id,))
                    completions = cursor.fetchall()
                db.commit()
            except Exception:
                db.rollback()
                raise
    except SyncOwnershipError:
        return jsonify({"error": "sync entry does not belong to the authenticated user"}), 403
    except SyncValidationError:
        return jsonify({"error": "completion references an unknown habit"}), 400

    return jsonify(
        {
            "habits": [habit_to_dto(row, habit_local_ids) for row in habits],
            "completions": [
                completion_to_dto(row, completion_local_ids, habit_local_ids) for row in completions
            ],
            "lastSync": timestamp,
        }
    )


if os.getenv("INIT_SCHEMA_ON_START", "true").lower() == "true":
    init_schema()


if __name__ == "__main__":
    port = int(os.getenv("PORT", os.getenv("FLASK_PORT", "5000")))
    debug = os.getenv("FLASK_DEBUG", "false").lower() == "true"
    # Binding all interfaces is required inside Render/container deployments.
    app.run(host="0.0.0.0", port=port, debug=debug)  # nosec B104

