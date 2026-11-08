import os

os.environ.setdefault("APP_SECRET_KEY", "test-only-secret-that-is-long-enough-for-unit-tests")
os.environ["INIT_SCHEMA_ON_START"] = "false"

import pytest

from backend_tidb import app as backend


class FakeCursor:
    def __init__(self, one_results=None, all_results=None):
        self.one_results = list(one_results or [])
        self.all_results = list(all_results or [])
        self.executed = []

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        return False

    def execute(self, query, params=None):
        self.executed.append((" ".join(query.split()), params))

    def executemany(self, query, params):
        self.executed.append((" ".join(query.split()), list(params)))

    def fetchone(self):
        return self.one_results.pop(0) if self.one_results else None

    def fetchall(self):
        return self.all_results.pop(0) if self.all_results else []


class FakeConnection:
    def __init__(self, cursor):
        self.fake_cursor = cursor
        self.committed = False
        self.rolled_back = False

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_value, traceback):
        return False

    def cursor(self):
        return self.fake_cursor

    def commit(self):
        self.committed = True

    def rollback(self):
        self.rolled_back = True


def authenticated_headers(user_id="user-1"):
    return {"Authorization": f"Bearer {backend.issue_token(user_id)}"}


def test_readiness_checks_database_connection(monkeypatch):
    cursor = FakeCursor()
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().get("/ready")

    assert response.status_code == 200
    assert response.get_json() == {"status": "ok", "database": "ok"}
    assert cursor.executed == [("SELECT 1", None)]


def test_readiness_hides_database_error_details(monkeypatch):
    def unavailable_connection():
        raise RuntimeError("sensitive connection detail")

    monkeypatch.setattr(backend, "connection", unavailable_connection)

    response = backend.app.test_client().get("/ready")

    assert response.status_code == 503
    assert response.get_json() == {"status": "unavailable", "database": "unavailable"}
    assert b"sensitive connection detail" not in response.data


def test_login_is_blocked_after_rate_limit(monkeypatch):
    timestamp = backend.now_ms()
    cursor = FakeCursor(
        one_results=[
            {
                "attempt_count": backend.LOGIN_MAX_ATTEMPTS,
                "window_started_at": timestamp,
                "blocked_until": timestamp + 60_000,
            },
            None,
        ]
    )
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().post(
        "/auth/login",
        json={"email": "person@example.com", "password": "incorrect-password"},
    )

    assert response.status_code == 429
    assert int(response.headers["Retry-After"]) > 0
    assert connection.committed
    assert not any("SELECT * FROM users" in query for query, _ in cursor.executed)


def test_failed_login_is_recorded_for_email_and_ip(monkeypatch):
    cursor = FakeCursor(one_results=[None, None, None, None, None])
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().post(
        "/auth/login",
        json={"email": "missing@example.com", "password": "incorrect-password"},
    )

    assert response.status_code == 401
    inserts = [query for query, _ in cursor.executed if "INSERT INTO login_attempts" in query]
    assert len(inserts) == 2
    assert connection.committed


def test_sync_rejects_habit_owned_by_another_user(monkeypatch):
    cursor = FakeCursor(one_results=[{"user_id": "user-2", "updated_at": 1}])
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().post(
        "/sync/user-1",
        headers=authenticated_headers(),
        json={"habits": [{"remoteId": "stolen-id", "title": "Changed"}], "completions": []},
    )

    assert response.status_code == 403
    assert connection.rolled_back
    assert not any("INSERT INTO habits" in query for query, _ in cursor.executed)


def test_sync_rejects_completion_owned_by_another_user(monkeypatch):
    cursor = FakeCursor(one_results=[{"user_id": "user-2", "updated_at": 1}])
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().post(
        "/sync/user-1",
        headers=authenticated_headers(),
        json={
            "habits": [],
            "completions": [
                {"remoteId": "stolen-completion", "habitRemoteId": "habit-1", "date": "2026-11-08"}
            ],
        },
    )

    assert response.status_code == 403
    assert connection.rolled_back


def test_tidb_tls_is_mandatory(monkeypatch):
    monkeypatch.delenv("TIDB_SSL_CA_CONTENT", raising=False)

    with pytest.raises(RuntimeError, match="TLS is required"):
        backend.tidb_ssl_ca_path()


def test_tidb_ssl_ca_content_must_be_pem(monkeypatch):
    monkeypatch.setenv("TIDB_SSL_CA_CONTENT", "not-a-certificate")

    with pytest.raises(RuntimeError, match="PEM CA certificate"):
        backend.tidb_ssl_ca_path()


def test_tidb_ssl_ca_content_is_written_to_runtime_file(monkeypatch, tmp_path):
    certificate = "-----BEGIN CERTIFICATE-----\\ntest-ca\\n-----END CERTIFICATE-----"
    monkeypatch.setenv("TIDB_SSL_CA_CONTENT", certificate)
    monkeypatch.setattr(backend, "BASE_DIR", tmp_path)

    path = backend.tidb_ssl_ca_path()

    assert path == str(tmp_path / "tidb_ca_runtime.pem")
    assert (tmp_path / "tidb_ca_runtime.pem").read_text(encoding="utf-8") == certificate.replace(
        "\\n", "\n"
    ) + "\n"


def test_connection_enables_certificate_and_hostname_verification(monkeypatch, tmp_path):
    ca_path = tmp_path / "ca.pem"
    ca_path.write_text("test certificate", encoding="utf-8")
    monkeypatch.setenv("TIDB_HOST", "database.example.com")
    monkeypatch.setenv("TIDB_USER", "user")
    monkeypatch.setenv("TIDB_PASSWORD", "password")
    monkeypatch.setattr(backend, "tidb_ssl_ca_path", lambda: str(ca_path))
    captured = {}
    monkeypatch.setattr(backend.pymysql, "connect", lambda **kwargs: captured.update(kwargs) or object())

    backend.connection()

    assert captured["ssl_ca"] == str(ca_path)
    assert captured["ssl_verify_cert"] is True
    assert captured["ssl_verify_identity"] is True
