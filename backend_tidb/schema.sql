CREATE TABLE IF NOT EXISTS users (
    -- UUID remoto ed email univoca identificano l'account senza usare gli id locali Room.
    id VARCHAR(64) PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    display_name VARCHAR(255),
    -- Il backend salva l'hash Werkzeug invece della password ricevuta dalla richiesta HTTP.
    password_hash TEXT,
    auth_provider VARCHAR(32) NOT NULL DEFAULT 'email',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

-- Definizioni delle abitudini del proprietario, con metadati per la sincronizzazione dei dispositivi.
CREATE TABLE IF NOT EXISTS habits (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT,
    emoji VARCHAR(32),
    color VARCHAR(32),
    -- Quantita intera e unita del contatore, con il tempo espresso in secondi.
    target_value INT NOT NULL DEFAULT 1,
    unit VARCHAR(64),
    -- Frequenza serializzata, orario locale e periodo di validita nel formato del protocollo client.
    active_days VARCHAR(64),
    reminder_time VARCHAR(16),
    start_date VARCHAR(16),
    end_date VARCHAR(16),
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    -- Tombstone che comunica l'eliminazione anche ai dispositivi che si sincronizzano in seguito.
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,

    -- Indice per il filtro utente e relazione remota dichiarata verso la tabella degli account.
    INDEX idx_habits_user_id (user_id),
    CONSTRAINT fk_habits_user
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE
);

-- Un progresso giornaliero separato dalla definizione dell'abitudine, con chiavi cloud e proprietario.
CREATE TABLE IF NOT EXISTS habit_completions (
    id VARCHAR(64) PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    habit_id VARCHAR(64) NOT NULL,
    date VARCHAR(16) NOT NULL,
    value INT NOT NULL DEFAULT 0,
    is_completed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    is_deleted BOOLEAN NOT NULL DEFAULT FALSE,

    -- Impedisce eventi duplicati per la stessa giornata dopo diversi incrementi o nuove sync.
    UNIQUE KEY uq_completion_user_habit_date (user_id, habit_id, date),
    INDEX idx_completions_user_id (user_id),
    INDEX idx_completions_habit_id (habit_id),

    -- Le chiavi esterne del server sono distinte dai collegamenti logici presenti nel database Room.
    CONSTRAINT fk_completions_user
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_completions_habit
        FOREIGN KEY (habit_id) REFERENCES habits(id)
        ON DELETE CASCADE
);

-- Istante dell'ultimo upload riuscito per account, restituito con lo stato da applicare al client.
CREATE TABLE IF NOT EXISTS sync_state (
    user_id VARCHAR(64) PRIMARY KEY,
    last_sync BIGINT NOT NULL,

    CONSTRAINT fk_sync_user
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE
);

-- Contatori persistenti del rate limiter, condivisi dai processi che usano questo database.
CREATE TABLE IF NOT EXISTS login_attempts (
    -- HMAC di email o IP con namespace distinti, non identificatori in chiaro.
    key_hash CHAR(64) PRIMARY KEY,
    attempt_count INT NOT NULL DEFAULT 0,
    -- Inizio finestra e termine blocco sono millisecondi Unix, con zero per nessun blocco.
    window_started_at BIGINT NOT NULL,
    blocked_until BIGINT NOT NULL DEFAULT 0,
    updated_at BIGINT NOT NULL,

    INDEX idx_login_attempts_updated_at (updated_at)
);
