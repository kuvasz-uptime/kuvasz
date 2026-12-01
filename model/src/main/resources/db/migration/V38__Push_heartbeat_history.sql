ALTER TABLE push_monitor
    ADD COLUMN heartbeat_history_enabled BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TYPE push_heartbeat_type AS ENUM ('HEARTBEAT', 'FAILURE', 'MISSED', 'PAUSED', 'RESUMED');

CREATE TABLE push_heartbeat_log
(
    id         BIGSERIAL PRIMARY KEY,
    monitor_id BIGINT                    NOT NULL REFERENCES push_monitor (id) ON DELETE CASCADE,
    type       push_heartbeat_type       NOT NULL,
    error      TEXT                      NULL,
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL
);

CREATE INDEX push_heartbeat_log_monitor_id_created_at_idx ON push_heartbeat_log USING btree (monitor_id, created_at, id)
    INCLUDE (type);
CREATE INDEX push_heartbeat_log_created_at_idx ON push_heartbeat_log USING btree (created_at);
CREATE INDEX push_heartbeat_log_pauses_idx ON push_heartbeat_log USING btree (monitor_id, created_at)
    WHERE type IN ('PAUSED', 'RESUMED');
