ALTER TABLE http_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';
ALTER TABLE push_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';
ALTER TABLE icmp_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';
ALTER TABLE tcp_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';
ALTER TABLE dns_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';
ALTER TABLE docker_monitor ADD COLUMN meta_values JSONB NOT NULL DEFAULT '{}';

DROP TRIGGER trg_reset_dns_snapshot_on_drift_config_change ON dns_monitor;

CREATE TRIGGER trg_reset_dns_snapshot_on_drift_config_change
    AFTER UPDATE
    ON dns_monitor
    FOR EACH ROW
    WHEN (
        OLD.drift_detection_enabled IS DISTINCT FROM NEW.drift_detection_enabled
        OR OLD.drift_record_types IS DISTINCT FROM NEW.drift_record_types
        OR OLD.record_matchers IS DISTINCT FROM NEW.record_matchers
        OR OLD.host IS DISTINCT FROM NEW.host
        OR OLD.resolver_host IS DISTINCT FROM NEW.resolver_host
        OR OLD.resolver_port IS DISTINCT FROM NEW.resolver_port
        OR OLD.transport IS DISTINCT FROM NEW.transport
        OR OLD.meta_values IS DISTINCT FROM NEW.meta_values
        )
EXECUTE FUNCTION reset_dns_snapshot_on_drift_config_change();
