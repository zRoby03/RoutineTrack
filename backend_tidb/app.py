from __future__ import annotations

# Backend HTTP eseguito sul server, distinto da Kotlin/Room sul dispositivo Android.
# Le annotazioni di tipo rinviate dal future import descrivono i dati, non li validano da sole.
# Moduli standard per hash/HMAC, ambiente, validazione, orologio, UUID e percorsi dei file.
import hashlib
import hmac
import os
import re
import time
import uuid
from pathlib import Path
from typing import Any

# PyMySQL esegue SQL su TiDB compatibile MySQL, non sul database SQLite del telefono.
# dotenv legge la configurazione locale, Flask gestisce HTTP e CORS gli eventuali client browser.
# itsdangerous firma i token temporizzati, Werkzeug genera e verifica gli hash delle password.
import pymysql
from dotenv import load_dotenv
from flask import Flask, jsonify, request
from flask_cors import CORS
from itsdangerous import BadSignature, SignatureExpired, URLSafeTimedSerializer
from werkzeug.security import check_password_hash, generate_password_hash

# Percorsi assoluti di modulo e schema, indipendenti dalla directory di avvio di Gunicorn.
BASE_DIR = Path(__file__).resolve().parent
SCHEMA_PATH = BASE_DIR / "schema.sql"

# Configurazione esterna: carica l'eventuale file locale senza incorporare credenziali nel sorgente.
load_dotenv(BASE_DIR / ".env")

# Oggetto WSGI esposto a Gunicorn come app:app e limite configurabile del body in byte.
app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = int(os.getenv("MAX_REQUEST_BYTES", "1048576"))

# Segreto obbligatorio dell'ambiente per firma dei token e HMAC del rate limiter.
APP_SECRET_KEY = os.getenv("APP_SECRET_KEY")
if not APP_SECRET_KEY:
    raise RuntimeError("APP_SECRET_KEY is required. Set it in the environment before starting the API.")

# Public serializer namespace, not a password or signing secret.
# Namespace pubblico del serializer, non una password o la chiave di firma.
TOKEN_SALT = "routinetrack-auth-v1"  # nosec B105
# Validita del token espressa in secondi e controllata durante l'autorizzazione della sync.
TOKEN_MAX_AGE_SECONDS = int(os.getenv("TOKEN_MAX_AGE_SECONDS", "2592000"))
# Soglie separate per email e IP, condivise tramite la tabella login_attempts.
LOGIN_MAX_ATTEMPTS = int(os.getenv("LOGIN_MAX_ATTEMPTS", "5"))
LOGIN_IP_MAX_ATTEMPTS = int(os.getenv("LOGIN_IP_MAX_ATTEMPTS", "25"))
# Finestre convertite in millisecondi per confrontarle con i timestamp SQL e now_ms.
LOGIN_WINDOW_MS = int(os.getenv("LOGIN_WINDOW_SECONDS", "900")) * 1000
LOGIN_BLOCK_MS = int(os.getenv("LOGIN_BLOCK_SECONDS", "900")) * 1000

# Origini browser esplicitamente ammesse: CORS non autentica il client nativo Android.
cors_origins = [origin.strip() for origin in os.getenv("CORS_ORIGINS", "").split(",") if origin.strip()]
if cors_origins:
    CORS(app, resources={r"/*": {"origins": cors_origins}})


# Decoratore Flask: richiama questa funzione dopo ogni richiesta per aggiornare gli header.
@app.after_request
def add_security_headers(response):
    # no-store limita le cache di dati personali, gli altri header restringono il comportamento dei browser.
    response.headers.setdefault("Cache-Control", "no-store")
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("X-Frame-Options", "DENY")
    response.headers.setdefault("Referrer-Policy", "no-referrer")
    return response


# Restituisce millisecondi Unix, formato condiviso con System.currentTimeMillis del client Kotlin.
def now_ms() -> int:
    return int(time.time() * 1000)


# Normalizza spazi e maiuscole, usando stringa vuota se il valore opzionale non viene fornito.
def normalize_email(value: str | None) -> str:
    return (value or "").strip().lower()


# Restituisce il body se e un oggetto JSON, altrimenti un dizionario vuoto da validare nell'endpoint.
def json_body() -> dict[str, Any]:
    # silent=True evita l'eccezione di parsing e lascia alle validazioni la gestione dei dati mancanti.
    data = request.get_json(silent=True)
    return data if isinstance(data, dict) else {}


# Crea un serializer firmato con timestamp: protegge l'integrita, non cifra il payload e non e JWT.
def token_serializer() -> URLSafeTimedSerializer:
    return URLSafeTimedSerializer(APP_SECRET_KEY, salt=TOKEN_SALT)


# Firma la sola identita utente da restituire dopo l'accesso, senza includere password o email.
def issue_token(user_id: str) -> str:
    return token_serializer().dumps({"user_id": user_id})


# Verifica header Bearer, firma, scadenza e proprietario della route.
# Restituisce None se autorizzato, oppure risposta JSON e codice HTTP 401/403.
def authorize_user(expected_user_id: str):
    # partition separa schema e token anche quando l'header e assente o incompleto.
    authorization = request.headers.get("Authorization", "")
    scheme, _, token = authorization.partition(" ")
    if scheme.lower() != "bearer" or not token:
        return jsonify({"error": "authentication required"}), 401

    try:
        # loads verifica firma e timestamp prima di rendere disponibile il dizionario del payload.
        payload = token_serializer().loads(token, max_age=TOKEN_MAX_AGE_SECONDS)
    except SignatureExpired:
        return jsonify({"error": "session expired"}), 401
    except BadSignature:
        return jsonify({"error": "invalid session"}), 401

    if payload.get("user_id") != expected_user_id:
        return jsonify({"error": "forbidden"}), 403
    return None


# Apre TLS verificato con righe come dizionari e commit esplicito.
# None usa il database configurato, stringa vuota apre senza database per permetterne la creazione.
def connection(database: str | None = None) -> pymysql.connections.Connection:
    # Il percorso CA viene preparato prima della connessione senza disabilitare la verifica TLS.
    ssl_ca = tidb_ssl_ca_path()
    # Argomenti da espandere con ** in pymysql.connect, prelevati dall'ambiente del solo backend.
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


# Valida il nome interpolato nella CREATE DATABASE: i placeholder %s non rappresentano identificatori.
def configured_database_name() -> str:
    name = os.getenv("TIDB_DATABASE", "RoutineTrack")
    if not re.fullmatch(r"[A-Za-z0-9_]+", name):
        raise RuntimeError("TIDB_DATABASE may contain only letters, numbers, and underscores.")
    return name


# Converte il certificato CA PEM dell'ambiente in file runtime e ne restituisce il percorso.
# Configurazione mancante o senza delimitatori PEM provoca un errore, non un TLS meno restrittivo.
def tidb_ssl_ca_path() -> str:
    # Supporta anche sequenze \n letterali inserite nel pannello delle variabili di ambiente.
    ssl_ca_content = (os.getenv("TIDB_SSL_CA_CONTENT") or "").replace("\\n", "\n").strip()
    if not ssl_ca_content:
        raise RuntimeError("TLS is required for TiDB. Set TIDB_SSL_CA_CONTENT to the CA certificate.")
    if (
        "-----BEGIN CERTIFICATE-----" not in ssl_ca_content
        or "-----END CERTIFICATE-----" not in ssl_ca_content
    ):
        raise RuntimeError("TIDB_SSL_CA_CONTENT must contain a PEM CA certificate.")
    # File ignorato da Git: contiene il certificato pubblico CA, non una chiave privata del server.
    cert_path = BASE_DIR / "tidb_ca_runtime.pem"
    cert_path.write_text(f"{ssl_ca_content}\n", encoding="utf-8")
    return str(cert_path)


# Chiave HMAC-SHA256 del rate limiter per non conservare email e IP in chiaro nei contatori.
def login_identifier_hash(scope: str, value: str) -> str:
    # scope separa il dominio delle chiavi email da quello delle chiavi IP.
    message = f"{scope}:{value.strip().lower()}".encode("utf-8")
    return hmac.new(APP_SECRET_KEY.encode("utf-8"), message, hashlib.sha256).hexdigest()


# Restituisce le coppie hash/soglia da controllare per account e indirizzo della richiesta.
def login_limit_keys(email: str) -> list[tuple[str, int]]:
    # Preferisce il primo indirizzo inoltrato dal proxy, poi ripiega su remote_addr di Flask.
    forwarded_for = request.headers.get("X-Forwarded-For", "")
    client_ip = forwarded_for.split(",", maxsplit=1)[0].strip() or request.remote_addr or "unknown"
    return [
        (login_identifier_hash("email", email), LOGIN_MAX_ATTEMPTS),
        (login_identifier_hash("ip", client_ip[:255]), LOGIN_IP_MAX_ATTEMPTS),
    ]


# Controlla le righe SQL e restituisce secondi residui arrotondati verso l'alto.
# Puo azzerare una finestra scaduta ma lascia il commit alla transazione dell'endpoint login.
def login_retry_after(cursor, keys: list[tuple[str, int]], timestamp: int) -> int:
    # Basta una chiave bloccata: conserva la maggiore attesa tra email e IP.
    retry_after_ms = 0
    for key_hash, _ in keys:
        # FOR UPDATE coordina lettura e aggiornamento della riga fra tentativi concorrenti.
        cursor.execute(
            "SELECT attempt_count, window_started_at, blocked_until FROM login_attempts "
            "WHERE key_hash = %s FOR UPDATE",
            (key_hash,),
        )
        # Una riga assente significa che la chiave non ha ancora un contatore.
        row = cursor.fetchone()
        if row is None:
            continue
        # Fine del blocco in millisecondi Unix, con zero come assenza di blocco.
        blocked_until = int(row["blocked_until"] or 0)
        if blocked_until > timestamp:
            retry_after_ms = max(retry_after_ms, blocked_until - timestamp)
        elif timestamp - int(row["window_started_at"]) >= LOGIN_WINDOW_MS:
            # Scaduta la finestra, azzera tentativi e blocco e registra il nuovo istante.
            cursor.execute(
                "UPDATE login_attempts SET attempt_count = 0, window_started_at = %s, "
                "blocked_until = 0, updated_at = %s WHERE key_hash = %s",
                (timestamp, timestamp, key_hash),
            )
    return max(0, (retry_after_ms + 999) // 1000)


# Incrementa i contatori e applica il blocco alle chiavi che raggiungono la soglia configurata.
def record_failed_login(cursor, keys: list[tuple[str, int]], timestamp: int) -> None:
    for key_hash, max_attempts in keys:
        cursor.execute(
            "SELECT attempt_count, window_started_at FROM login_attempts WHERE key_hash = %s FOR UPDATE",
            (key_hash,),
        )
        # Riparte da uno per finestra nuova, altrimenti incrementa il contatore ancora valido.
        row = cursor.fetchone()
        if row is None or timestamp - int(row["window_started_at"]) >= LOGIN_WINDOW_MS:
            attempts = 1
            window_started_at = timestamp
        else:
            attempts = int(row["attempt_count"]) + 1
            window_started_at = int(row["window_started_at"])
        # L'upsert conserva una sola riga per hash e la scadenza del blocco eventualmente raggiunto.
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


# Dopo il successo cancella i contatori delle chiavi email/IP con un'esecuzione parametrizzata multipla.
def clear_login_attempts(cursor, keys: list[tuple[str, int]]) -> None:
    cursor.executemany("DELETE FROM login_attempts WHERE key_hash = %s", [(key_hash,) for key_hash, _ in keys])


# Errore applicativo interno per id appartenente ad altri utenti, poi tradotto in HTTP 403.
class SyncOwnershipError(Exception):
    pass


# Errore applicativo per un riferimento a un'abitudine non disponibile, poi tradotto in HTTP 400.
class SyncValidationError(Exception):
    pass


# Crea database e tabelle idempotenti e verifica le colonne di periodo gia previste dal servizio.
def init_schema() -> None:
    # La suddivisione per punto e virgola e adatta a questo schema, non a script SQL arbitrari.
    statements = [
        statement.strip()
        for statement in SCHEMA_PATH.read_text(encoding="utf-8").split(";")
        if statement.strip()
    ]
    # Il nome validato viene usato come identificatore, non come un valore SQL ricevuto dal client.
    database_name = configured_database_name()
    # I context manager chiudono le risorse mentre la persistenza viene confermata esplicitamente.
    with connection(database="") as db:
        with db.cursor() as cursor:
            cursor.execute(f"CREATE DATABASE IF NOT EXISTS `{database_name}`")
        db.commit()

    # Applica schema e compatibilita nel database remoto, senza intervenire sul database Room.
    with connection(database=database_name) as db:
        with db.cursor() as cursor:
            for statement in statements:
                cursor.execute(statement)
            ensure_column(cursor, "habits", "start_date", "VARCHAR(16)")
            ensure_column(cursor, "habits", "end_date", "VARCHAR(16)")
        db.commit()


# Aggiunge una colonna mancante usando nomi e definizione costanti forniti solo da init_schema.
def ensure_column(cursor: pymysql.cursors.DictCursor, table: str, column: str, definition: str) -> None:
    cursor.execute(f"SHOW COLUMNS FROM {table} LIKE %s", (column,))
    if cursor.fetchone() is None:
        cursor.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")


# Traduce una riga SQL snake_case nel contratto camelCase HabitSyncDto di Android.
# local_ids conserva le correlazioni della richiesta POST e puo mancare nei download GET.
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


# Traduce un progresso SQL in CompletionSyncDto includendo riferimenti remoti e correlazioni locali.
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



# GET di liveness: verifica il processo Flask, non la connessione TiDB.
@app.get("/health")
def health():
    return jsonify({"status": "ok"})


# GET di readiness: esegue SELECT 1 su una connessione reale per verificare anche TiDB.
@app.get("/ready")
def readiness():
    try:
        with connection() as db:
            with db.cursor() as cursor:
                cursor.execute("SELECT 1")
    # Restituisce 503 senza divulgare credenziali o dettagli tecnici di connessione/configurazione.
    except (KeyError, OSError, RuntimeError, ValueError, pymysql.MySQLError):
        return jsonify({"status": "unavailable", "database": "unavailable"}), 503
    return jsonify({"status": "ok", "database": "ok"})


# Indice pubblico in JSON degli endpoint, non una pagina Web interattiva del client Android.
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


# POST di registrazione: valida i campi, salva l'hash e restituisce identita e token con HTTP 201.
@app.post("/auth/register")
def register():
    # Campi del body JSON della richiesta corrente, con email normalizzata e nome opzionale.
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

    # UUID remoto casuale e timestamp usato per creazione e prima modifica dell'account.
    user_id = uuid.uuid4().hex
    timestamp = now_ms()
    try:
        with connection() as db:
            with db.cursor() as cursor:
                # Valori separati dal testo SQL tramite %s, inclusa la password trasformata in hash.
                cursor.execute(
                    """
                    INSERT INTO users(
                        id, email, display_name, password_hash, auth_provider, created_at, updated_at
                    ) VALUES (%s, %s, %s, %s, 'email', %s, %s)
                    """,
                    (user_id, email, display_name, generate_password_hash(password), timestamp, timestamp),
                )
            db.commit()
    # Il vincolo UNIQUE dell'email produce il conflitto HTTP gestito dal client.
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


# POST di accesso: controlla il rate limiter e l'hash prima di emettere il token temporizzato.
@app.post("/auth/login")
def login():
    # La password vive nella richiesta, mentre SQL restituisce solo il suo hash persistito.
    data = json_body()
    email = normalize_email(data.get("email"))
    password = data.get("password") or ""
    if not email or not password:
        return jsonify({"error": "email and password are required"}), 400

    # Hash e soglie dei due contatori vengono usati dentro la medesima transazione login.
    timestamp = now_ms()
    keys = login_limit_keys(email)
    with connection() as db:
        try:
            with db.cursor() as cursor:
                # Se un limite e attivo, Retry-After comunica i secondi di attesa e la risposta vale 429.
                retry_after = login_retry_after(cursor, keys, timestamp)
                if retry_after > 0:
                    db.commit()
                    response = jsonify({"error": "too many login attempts; try again later"})
                    response.headers["Retry-After"] = str(retry_after)
                    return response, 429

                # Cerca per email parametrizzata senza interpolare input del client nella query.
                cursor.execute("SELECT * FROM users WHERE email = %s", (email,))
                user = cursor.fetchone()
                # La valutazione corta evita accessi a campi di un account inesistente.
                password_matches = bool(
                    user
                    and user.get("password_hash")
                    and check_password_hash(user["password_hash"], password)
                )
                if not password_matches:
                    record_failed_login(cursor, keys, timestamp)
                    db.commit()
                    return jsonify({"error": "invalid credentials"}), 401

                # Il login riuscito elimina i fallimenti accumulati dalle due chiavi della richiesta.
                clear_login_attempts(cursor, keys)
            db.commit()
        # Un errore imprevisto annulla le scritture della transazione e risale a Flask.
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



# GET autenticato dello stato completo dell'utente, incluse le cancellazioni logiche.
@app.get("/sync/<user_id>")
def get_sync_data(user_id: str):
    # Conoscere un UUID non basta: il token deve autorizzare lo stesso utente della route.
    auth_error = authorize_user(user_id)
    if auth_error:
        return auth_error

    with connection() as db:
        with db.cursor() as cursor:
            # Tre query filtrate per proprietario: definizioni, progressi e timestamp dell'ultimo upload.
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


# POST autenticato: controlla proprieta/riferimenti, esegue gli upsert e restituisce lo stato aggiornato.
@app.post("/sync/<user_id>")
def sync_data(user_id: str):
    auth_error = authorize_user(user_id)
    if auth_error:
        return auth_error

    data = json_body()
    # Liste vuote sono valide, ma ogni elemento deve essere un oggetto JSON prima di usarne i campi.
    habits_payload = data.get("habits", [])
    completions_payload = data.get("completions", [])
    if not isinstance(habits_payload, list) or not isinstance(completions_payload, list):
        return jsonify({"error": "habits and completions must be arrays"}), 400
    if any(not isinstance(item, dict) for item in [*habits_payload, *completions_payload]):
        return jsonify({"error": "sync entries must be objects"}), 400

    # Mappe remote->local per la risposta e local->remote per collegare elementi nuovi della richiesta.
    habit_local_ids: dict[str, int] = {}
    completion_local_ids: dict[str, int] = {}
    local_habit_to_remote: dict[int, str] = {}
    # Liste preparate con payload e id remoti, prima delle letture transazionali del database.
    prepared_habits: list[tuple[dict[str, Any], str]] = []
    prepared_completions: list[tuple[dict[str, Any], str, str]] = []

    timestamp = now_ms()
    # Gli id locali correlano soltanto il dispositivo, mentre un remoteId assente ottiene un UUID.
    for habit in habits_payload:
        remote_id = habit.get("remoteId") or uuid.uuid4().hex
        prepared_habits.append((habit, remote_id))
        local_id = habit.get("localId")
        if local_id is not None:
            habit_local_ids[remote_id] = local_id
            local_habit_to_remote[local_id] = remote_id

    # Risolve il riferimento anche se progresso e abitudine nuova sono inviati nello stesso POST.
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
                    # Prima di scrivere controlla sotto lock a chi appartengono tutte le chiavi ricevute.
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

                    # Verifica anche che ogni progresso faccia riferimento a un'abitudine del proprietario.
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

                    # Last-write-wins: scarta un aggiornamento se il timestamp remoto e piu recente.
                    for habit, remote_id in prepared_habits:
                        existing = existing_habits[remote_id]
                        incoming_updated_at = int(habit.get("updatedAt") or timestamp)
                        if existing and int(existing["updated_at"]) > incoming_updated_at:
                            continue

                        # Upsert dei contenuti: non cambia il proprietario gia verificato del record.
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

                    # Applica lo stesso confronto di versioni ai progressi giornalieri.
                    for completion, remote_id, habit_remote_id in prepared_completions:
                        existing = existing_completions[remote_id]
                        incoming_updated_at = int(completion.get("updatedAt") or timestamp)
                        if existing and int(existing["updated_at"]) > incoming_updated_at:
                            continue

                        # L'indice unico utente/abitudine/data conserva un solo progresso per giornata.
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

                    # Registra il sync e legge le righe complete da riconciliare nel database Room.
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
                # Rende persistenti insieme le modifiche della richiesta dopo tutti i controlli.
                db.commit()
            except Exception:
                # Anche una validazione fallita a meta operazione provoca rollback e nessun salvataggio parziale.
                db.rollback()
                raise
    # Traduce errori applicativi attesi in risposte REST senza esporre SQL o dettagli del database.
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


# L'importazione WSGI inizializza lo schema solo se configurato, mentre i test lo disattivano.
if os.getenv("INIT_SCHEMA_ON_START", "true").lower() == "true":
    init_schema()


# Avvio diretto di sviluppo: Gunicorn importa app e non entra in questo blocco.
if __name__ == "__main__":
    # Render passa PORT, mentre FLASK_PORT e il ripiego per il server locale.
    port = int(os.getenv("PORT", os.getenv("FLASK_PORT", "5000")))
    # Il debugger resta disabilitato salvo attivazione esplicita tramite ambiente.
    debug = os.getenv("FLASK_DEBUG", "false").lower() == "true"
    # Binding all interfaces is required inside Render/container deployments.
    app.run(host="0.0.0.0", port=port, debug=debug)  # nosec B104

