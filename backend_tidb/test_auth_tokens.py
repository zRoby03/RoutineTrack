import os

# Configurazione riservata ai test: impedisce inizializzazione TiDB e usa un segreto fittizio non produttivo.
os.environ.setdefault("APP_SECRET_KEY", "test-only-secret-that-is-long-enough-for-unit-tests")
os.environ["INIT_SCHEMA_ON_START"] = "false"

# pytest raccoglie le funzioni test_ e fornisce fixture come monkeypatch per ripristinare l'ambiente.
import pytest

from backend_tidb.app import app, authorize_user, configured_database_name, issue_token


# Estrae il codice dalla coppia Flask (risposta, status) restituita dagli errori di autorizzazione.
def status_code(response_tuple) -> int:
    return response_tuple[1]


# Un token emesso dal servizio autorizza soltanto la medesima identita nel contesto della richiesta.
def test_valid_token_authorizes_matching_user():
    token = issue_token("user-1")

    with app.test_request_context(headers={"Authorization": f"Bearer {token}"}):
        assert authorize_user("user-1") is None


# Header assente: il controllo deve terminare con 401 senza accedere al database.
def test_missing_token_is_rejected():
    with app.test_request_context():
        assert status_code(authorize_user("user-1")) == 401


# Una stringa non firmata non puo sostituire una credenziale valida.
def test_invalid_token_is_rejected():
    with app.test_request_context(headers={"Authorization": "Bearer invalid"}):
        assert status_code(authorize_user("user-1")) == 401


# La firma corretta non basta se l'utente della route non coincide con quello del payload.
def test_token_cannot_access_another_user():
    token = issue_token("user-1")

    with app.test_request_context(headers={"Authorization": f"Bearer {token}"}):
        assert status_code(authorize_user("user-2")) == 403


# Il client Flask in-process verifica il filtro dell'endpoint, senza avviare un server HTTP esterno.
def test_sync_endpoint_requires_authentication_before_database_access():
    response = app.test_client().get("/sync/user-1")

    assert response.status_code == 401
    assert response.get_json() == {"error": "authentication required"}


# monkeypatch modifica temporaneamente l'ambiente e verifica il rifiuto di un identificatore SQL ostile.
def test_database_name_rejects_sql_identifiers(monkeypatch):
    monkeypatch.setenv("TIDB_DATABASE", "RoutineTrack; DROP DATABASE RoutineTrack")

    with pytest.raises(RuntimeError):
        configured_database_name()
