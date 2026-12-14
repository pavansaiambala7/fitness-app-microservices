-- AI service schema, version 1 (PostgreSQL). Replaces the MongoDB "recommendations" collection.
-- The pgvector embeddings table is created by LangChain4j itself when that store is enabled.

CREATE TABLE recommendations (
    id               VARCHAR(36)   PRIMARY KEY,
    activity_id      VARCHAR(36)   NOT NULL,
    user_id          VARCHAR(64)   NOT NULL,
    activity_type    VARCHAR(32)   NOT NULL,
    duration_minutes INTEGER       NOT NULL,
    calories_burned  INTEGER       NOT NULL,
    summary          VARCHAR(20000) NOT NULL,
    diet_guidance    VARCHAR(4000),
    hydration_plan   VARCHAR(4000),
    generated_by     VARCHAR(32)   NOT NULL,
    rag_grounded     BOOLEAN       NOT NULL,
    created_at       TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    -- One recommendation per activity: what makes redelivered messages harmless.
    CONSTRAINT uk_recommendations_activity UNIQUE (activity_id)
);

-- "My latest recommendations": filter by user, newest first.
CREATE INDEX idx_recommendations_user_created ON recommendations (user_id, created_at DESC);

-- @ElementCollection table: no id of its own; identified by owner + position.
CREATE TABLE recommendation_items (
    recommendation_id VARCHAR(36)   NOT NULL REFERENCES recommendations (id) ON DELETE CASCADE,
    position          INTEGER       NOT NULL,
    category          VARCHAR(32)   NOT NULL,
    text              VARCHAR(1000) NOT NULL,
    PRIMARY KEY (recommendation_id, position)
);
