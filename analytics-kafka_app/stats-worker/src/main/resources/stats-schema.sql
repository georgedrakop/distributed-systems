-- Η βάση του stats-worker: δικό του schema στην ίδια PostgreSQL με το govapp. Τρέχει σε κάθε εκκίνηση.
CREATE SCHEMA IF NOT EXISTS stats;

-- Τα γεγονότα που έχουν ήδη εφαρμοστεί: μια δεύτερη παράδοση του ίδιου eventId αγνοείται (idempotent consumer).
CREATE TABLE IF NOT EXISTS stats.processed_event (
    event_id        VARCHAR(64) PRIMARY KEY,
    event_type      VARCHAR(40) NOT NULL,
    kafka_partition INT         NOT NULL,
    kafka_offset    BIGINT      NOT NULL,
    worker          VARCHAR(64) NOT NULL,
    processed_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS stats.department (
    department_id BIGINT PRIMARY KEY,
    name          VARCHAR(255)
);

-- Η εικόνα κάθε αιτήματος όπως προκύπτει από τα γεγονότα. updated_at: πότε έγινε η αλλαγή στο govapp,
-- ώστε ένα παλαιότερο γεγονός να μη γράφει πάνω σε νεότερη κατάσταση.
CREATE TABLE IF NOT EXISTS stats.application_state (
    application_id BIGINT PRIMARY KEY,
    department_id  BIGINT,
    status         VARCHAR(16) NOT NULL,
    overdue        BOOLEAN     NOT NULL DEFAULT FALSE,
    submitted_at   TIMESTAMPTZ,
    decided_at     TIMESTAMPTZ,
    updated_at     TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS stats.report_state (
    report_id     BIGINT PRIMARY KEY,
    department_id BIGINT,
    status        VARCHAR(16) NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS stats.counter (
    name  VARCHAR(40) PRIMARY KEY,
    value BIGINT NOT NULL
);

INSERT INTO stats.counter (name, value) VALUES ('duplicates', 0) ON CONFLICT (name) DO NOTHING;
