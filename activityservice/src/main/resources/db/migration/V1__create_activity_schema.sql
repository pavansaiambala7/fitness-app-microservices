-- Activity service schema, version 1 (MySQL 8, InnoDB).
-- Hibernate runs with ddl-auto=validate against this; Flyway owns every change.

CREATE TABLE activities (
    id                 VARCHAR(36)  NOT NULL,
    user_id            VARCHAR(64)  NOT NULL,
    type               VARCHAR(32)  NOT NULL,
    duration_minutes   INT          NOT NULL,
    calories_burned    INT          NOT NULL,
    calorie_method     VARCHAR(16)  NOT NULL,
    intensity          VARCHAR(16)  NOT NULL,
    steps_count        INT          NULL,
    average_heart_rate INT          NULL,
    distance_km        DOUBLE       NULL,
    start_time         DATETIME(6)  NOT NULL,
    additional_metrics VARCHAR(4000) NULL,
    version            BIGINT       NOT NULL,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    -- The natural key. The service checks it first for a friendly message, but only this
    -- constraint is race-free: two concurrent identical requests cannot both commit.
    CONSTRAINT uk_activities_user_type_start UNIQUE (user_id, type, start_time),
    -- Every query filters by user and most sort or range by start time.
    INDEX idx_activities_user_start (user_id, start_time)
) ENGINE = InnoDB;

CREATE TABLE exercises (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    name         VARCHAR(100) NOT NULL,
    muscle_group VARCHAR(32)  NOT NULL,
    equipment    VARCHAR(32)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_exercises_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE exercise_sets (
    id          VARCHAR(36) NOT NULL,
    activity_id VARCHAR(36) NOT NULL,
    exercise_id BIGINT      NOT NULL,
    set_number  INT         NOT NULL,
    reps        INT         NOT NULL,
    weight_kg   DOUBLE      NULL,
    rpe         DOUBLE      NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_sets_activity_number UNIQUE (activity_id, set_number),
    -- Deleting a session deletes its sets in the database too, not only through JPA cascade.
    CONSTRAINT fk_sets_activity FOREIGN KEY (activity_id) REFERENCES activities (id) ON DELETE CASCADE,
    CONSTRAINT fk_sets_exercise FOREIGN KEY (exercise_id) REFERENCES exercises (id)
) ENGINE = InnoDB;
