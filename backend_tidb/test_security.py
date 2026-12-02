import os

# Isolamento della suite: segreto di esempio e schema all'avvio disattivato, senza credenziali TiDB reali.
os.environ.setdefault("APP_SECRET_KEY", "test-only-secret-that-is-long-enough-for-unit-tests")
os.environ["INIT_SCHEMA_ON_START"] = "false"

# Fixture e assert della suite, non dipendenze richieste al client Android o al server in produzione.
import pytest

from backend_tidb import app as backend


# Test double del cursore SQL: conserva query/parametri e fornisce risultati gia preparati.
class FakeCursor:
    # Copia le code delle risposte singole/multiple per non modificare le liste fornite dal test.
    def __init__(self, one_results=None, all_results=None):
        # Stato del fake: code consumabili e registro delle query per le asserzioni.
        self.one_results = list(one_results or [])
        self.all_results = list(all_results or [])
        self.executed = []

    # Consente al fake di essere usato nello stesso blocco with del cursore PyMySQL reale.
    def __enter__(self):
        return self

    # False non sopprime eventuali eccezioni emerse nel blocco di test.
    def __exit__(self, exc_type, exc_value, traceback):
        return False

    # Registra l'istruzione normalizzando gli spazi, senza eseguire SQL.
    def execute(self, query, params=None):
        self.executed.append((" ".join(query.split()), params))

    # Variante multipla del registro, usata dalla cancellazione dei contatori login.
    def executemany(self, query, params):
        self.executed.append((" ".join(query.split()), list(params)))

    # Consuma una risposta preparata oppure restituisce None per una ricerca senza righe.
    def fetchone(self):
        return self.one_results.pop(0) if self.one_results else None

    # Consuma una lista di righe preparata oppure restituisce una lista vuota.
    def fetchall(self):
        return self.all_results.pop(0) if self.all_results else []


# Connessione fittizia che permette di verificare commit e rollback senza contattare TiDB.
class FakeConnection:
    # Associa il cursore e inizializza gli indicatori delle operazioni transazionali osservate.
    def __init__(self, cursor):
        self.fake_cursor = cursor
        self.committed = False
        self.rolled_back = False

    # Mantiene il contratto context manager della connessione reale.
    def __enter__(self):
        return self

    # Lascia propagare le eccezioni per verificare la gestione applicativa del rollback.
    def __exit__(self, exc_type, exc_value, traceback):
        return False

    # Espone il cursore iniettato dal test, evitando qualunque driver o socket reale.
    def cursor(self):
        return self.fake_cursor

    # Segna che l'endpoint ha richiesto di rendere persistenti le modifiche.
    def commit(self):
        self.committed = True

    # Segna l'annullamento delle modifiche per un errore o un controllo di sicurezza fallito.
    def rollback(self):
        self.rolled_back = True


# Header firmato con il serializer applicativo e con il segreto fittizio della sola suite.
def authenticated_headers(user_id="user-1"):
    return {"Authorization": f"Bearer {backend.issue_token(user_id)}"}


# monkeypatch sostituisce connection e controlla che /ready esegua davvero SELECT 1.
def test_readiness_checks_database_connection(monkeypatch):
    cursor = FakeCursor()
    connection = FakeConnection(cursor)
    monkeypatch.setattr(backend, "connection", lambda: connection)

    response = backend.app.test_client().get("/ready")

    assert response.status_code == 200
    assert response.get_json() == {"status": "ok", "database": "ok"}
    assert cursor.executed == [("SELECT 1", None)]


# Verifica 503 e assenza di dettagli sensibili quando la connessione fallisce.
def test_readiness_hides_database_error_details(monkeypatch):
    # Fake locale che simula un problema prima di aprire qualunque connessione reale.
    def unavailable_connection():
        raise RuntimeError("sensitive connection detail")

    monkeypatch.setattr(backend, "connection", unavailable_connection)

    response = backend.app.test_client().get("/ready")

    assert response.status_code == 503
    assert response.get_json() == {"status": "unavailable", "database": "unavailable"}
    assert b"sensitive connection detail" not in response.data


# Un contatore bloccato deve produrre 429/Retry-After prima della lettura delle credenziali utenti.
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


# Credenziali errate aggiornano due chiavi del rate limiter, per email e per IP.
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


# Un id abitudine di un altro account deve causare rollback e nessun INSERT.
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


# Anche i progressi, non solo le definizioni, devono appartenere all'utente autenticato.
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


# L'assenza di CA non deve trasformarsi in una connessione con verifica TLS disabilitata.
def test_tidb_tls_is_mandatory(monkeypatch):
    monkeypatch.delenv("TIDB_SSL_CA_CONTENT", raising=False)

    with pytest.raises(RuntimeError, match="TLS is required"):
        backend.tidb_ssl_ca_path()


# La validazione iniziale richiede i delimitatori PEM prima di scrivere il file runtime.
def test_tidb_ssl_ca_content_must_be_pem(monkeypatch):
    monkeypatch.setenv("TIDB_SSL_CA_CONTENT", "not-a-certificate")

    with pytest.raises(RuntimeError, match="PEM CA certificate"):
        backend.tidb_ssl_ca_path()


# tmp_path confina il certificato fittizio nella directory temporanea gestita da pytest.
def test_tidb_ssl_ca_content_is_written_to_runtime_file(monkeypatch, tmp_path):
    certificate = "-----BEGIN CERTIFICATE-----\\ntest-ca\\n-----END CERTIFICATE-----"
    monkeypatch.setenv("TIDB_SSL_CA_CONTENT", certificate)
    monkeypatch.setattr(backend, "BASE_DIR", tmp_path)

    path = backend.tidb_ssl_ca_path()

    assert path == str(tmp_path / "tidb_ca_runtime.pem")
    assert (tmp_path / "tidb_ca_runtime.pem").read_text(encoding="utf-8") == certificate.replace(
        "\\n", "\n"
    ) + "\n"


# Intercetta gli argomenti del driver per verificare CA, certificato e hostname senza rete.
def test_connection_enables_certificate_and_hostname_verification(monkeypatch, tmp_path):
    ca_path = tmp_path / "ca.pem"
    ca_path.write_text("test certificate", encoding="utf-8")
    monkeypatch.setenv("TIDB_HOST", "database.example.com")
    monkeypatch.setenv("TIDB_USER", "user")
    monkeypatch.setenv("TIDB_PASSWORD", "password")
    monkeypatch.setattr(backend, "tidb_ssl_ca_path", lambda: str(ca_path))
    # Dizionario di cattura alimentato dalla lambda che sostituisce pymysql.connect.
    captured = {}
    monkeypatch.setattr(backend.pymysql, "connect", lambda **kwargs: captured.update(kwargs) or object())

    backend.connection()

    assert captured["ssl_ca"] == str(ca_path)
    assert captured["ssl_verify_cert"] is True
    assert captured["ssl_verify_identity"] is True
