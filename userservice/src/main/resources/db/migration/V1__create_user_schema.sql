-- User service schema, version 1.
--
-- Flyway applies files named V<n>__<description>.sql in version order, exactly once, and
-- records each in flyway_schema_history with a checksum. Never edit a migration that has
-- been applied anywhere: add V2__..., V3__... instead. Hibernate runs with
-- ddl-auto=validate, so it only checks that the entities match what is here.

CREATE TABLE users (
    id                 VARCHAR(64)      PRIMARY KEY,   -- the Keycloak subject
    email              VARCHAR(255),
    first_name         VARCHAR(255),
    last_name          VARCHAR(255),
    date_of_birth      DATE,
    gender             VARCHAR(16),
    weight_kg          DOUBLE PRECISION,
    height_cm          DOUBLE PRECISION,
    activity_level     VARCHAR(32)      NOT NULL,
    fitness_goal       VARCHAR(32)      NOT NULL,
    daily_calorie_goal INTEGER,
    daily_step_goal    INTEGER,
    version            BIGINT           NOT NULL,
    created_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_users_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER'))
);

-- The admin search filters on these and sorts by creation time.
CREATE INDEX idx_users_goal ON users (fitness_goal);
CREATE INDEX idx_users_created_at ON users (created_at DESC);

-- INCREMENT BY must equal the entity's allocationSize (50): Hibernate reserves a block of
-- 50 ids per sequence call and hands them out from memory.
CREATE SEQUENCE body_measurements_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE body_measurements (
    id               BIGINT           PRIMARY KEY,
    user_id          VARCHAR(64)      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    weight_kg        DOUBLE PRECISION NOT NULL,
    body_fat_percent DOUBLE PRECISION,
    waist_cm         DOUBLE PRECISION,
    measured_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    notes            VARCHAR(500),
    CONSTRAINT ck_measurement_weight CHECK (weight_kg BETWEEN 20 AND 400)
);

-- Serves "latest measurement" and the paged history: both filter by user, order by time.
CREATE INDEX idx_measurements_user_time ON body_measurements (user_id, measured_at DESC);

CREATE SEQUENCE audit_log_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE audit_log (
    id          BIGINT       PRIMARY KEY,
    user_id     VARCHAR(64),
    action      VARCHAR(64)  NOT NULL,
    outcome     VARCHAR(16)  NOT NULL,
    detail      VARCHAR(1000),
    request_id  VARCHAR(64),
    occurred_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_audit_user_time ON audit_log (user_id, occurred_at DESC);
