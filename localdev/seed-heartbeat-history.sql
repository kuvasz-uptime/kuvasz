-- Seeds push monitors with a heartbeat history, one for every scenario the history of a push monitor can show, to try
-- the chart and the list of the heartbeats on their details pages:
--   - Every-minute sync job:      a heartbeat in every minute for 7 days (paging, a dense chart, short periods), with a
--                                 25 minutes long outage 2 days ago, marked by a missed heartbeat in every minute of it
--   - Nightly database backup:    a heartbeat every night at around 02:00 for 30 days (a sparse chart, the 7 and 30
--                                 days periods), one night it ran late, another one it failed with an error, and it
--                                 was paused (disabled) for 6 nights, so nothing was recorded until it was resumed
--   - Flaky export job:           a signal in every 5 minutes for 3 days, some of them failures with different errors
--                                 (the type filter), a single failure doesn't reach the failure count threshold of 3,
--                                 but a streak of 3 failures opened an incident
--   - Stopped queue worker:       it stopped sending heartbeats 5 hours ago, so it's down, with a missed heartbeat in
--                                 every 10 minutes since then (the checks of the running app keep adding them)
--   - New job, nothing yet:       the history is on, but nothing has been recorded yet (the empty chart and list)
--   - Legacy job without history: the history is off, so its page has no heartbeat history at all
--   - Hourly report job:          a heartbeat in every hour since it was resumed 4 days ago, after a pause that started
--                                 45 days ago: everything else before the retention of the dev config (30 days) is
--                                 deleted, but the start of a pause is kept until the pause ends before the retention,
--                                 so its pause reaches over the start of every period
--   - Partner API poller:         a heartbeat in every 30 minutes, but it was paused from 9 days ago until 18 hours
--                                 ago, so the pause reaches over the start of the 1 day and the 7 days periods
--
-- Usage (with the localdev postgres container running, and the DB already migrated by the app at least once):
--   docker exec -i postgres16 psql -U postgres -v ON_ERROR_STOP=1 < localdev/seed-heartbeat-history.sql
--
-- It can be re-run any time: the previously seeded monitors (with their history and events) are dropped first, and
-- every timestamp is relative to now().
--
-- Seed it while the app is RUNNING: application-dev.yml defines the push monitors, and on startup every push monitor
-- that is not in there is deleted, together with its history. For the same reason the push monitors are read-only on
-- the Web UI (so is the switch of the heartbeat history in their form), unless push-monitors is removed from it.
-- The checks of the running app keep going: the monitors that don't get heartbeats (see the curl commands below) get
-- missed heartbeats, and go down, just like real ones. To send a heartbeat or a failure to a seeded monitor:
--   curl -X POST "http://localhost:8080/api/v2/push-monitors/heartbeats/demo-<md5 of its name>"
--   curl -X POST "http://localhost:8080/api/v2/push-monitors/heartbeats/demo-<md5 of its name>/failure" \
--     -H 'Content-Type: application/json' -d '{"error": "something went wrong"}'
-- The client secrets are listed at the end of the script.

SET search_path TO kuvasz;

BEGIN;

-- Every run produces the same shape of data
SELECT setseed(0.56);

CREATE TEMP TABLE seed_push_monitor ON COMMIT DROP AS
SELECT *
FROM (VALUES
          ('Every-minute sync job', 60, 30, 1, true),
          ('Nightly database backup', 86400, 3600, 1, true),
          ('Flaky export job', 300, 60, 3, true),
          ('Stopped queue worker', 600, 60, 1, true),
          ('New job, nothing yet', 3600, 300, 1, true),
          ('Legacy job without history', 3600, 300, 1, false),
          ('Hourly report job', 3600, 300, 1, true),
          ('Partner API poller', 1800, 300, 1, true)
     ) AS m(name, heartbeat_interval, grace_period, failure_count_threshold, heartbeat_history_enabled);

DELETE FROM push_monitor WHERE name IN (SELECT name FROM seed_push_monitor);

-- Created long before their histories start, as a pause whose start is not known can't start before its monitor
INSERT INTO push_monitor (name, heartbeat_interval, grace_period, enabled, client_secret, category,
                          failure_count_threshold, heartbeat_history_enabled, created_at)
SELECT name, heartbeat_interval, grace_period, true, 'demo-' || md5(name), 'Heartbeat history demo',
       failure_count_threshold, heartbeat_history_enabled, now() - interval '60 days'
FROM seed_push_monitor;

CREATE TEMP TABLE seed_heartbeat
(
    monitor_name TEXT,
    type         push_heartbeat_type,
    error        TEXT,
    created_at   TIMESTAMPTZ
) ON COMMIT DROP;

CREATE TEMP TABLE seed_event
(
    monitor_name TEXT,
    status       uptime_status,
    error        TEXT,
    started_at   TIMESTAMPTZ,
    ended_at     TIMESTAMPTZ
) ON COMMIT DROP;

-- Every-minute sync job: a heartbeat in every minute (a few seconds late at most), except during the outage, which
-- has a missed heartbeat in every minute instead, from the end of the first interval and grace period on
CREATE TEMP TABLE seed_sync_outage ON COMMIT DROP AS
SELECT date_trunc('minute', now() - interval '2 days 3 hours') AS started_at,
       date_trunc('minute', now() - interval '2 days 3 hours') + interval '25 minutes' AS ended_at;

INSERT INTO seed_heartbeat
SELECT 'Every-minute sync job', 'HEARTBEAT'::push_heartbeat_type, NULL, slot + make_interval(secs => random() * 4)
FROM generate_series(date_trunc('minute', now() - interval '7 days'), now() - interval '20 seconds',
                     interval '1 minute') AS slot,
     seed_sync_outage o
WHERE slot NOT BETWEEN o.started_at AND o.ended_at;

INSERT INTO seed_heartbeat
SELECT 'Every-minute sync job', 'MISSED'::push_heartbeat_type, NULL, missed
FROM seed_sync_outage o,
     generate_series(o.started_at + interval '90 seconds', o.ended_at - interval '1 second',
                     interval '1 minute') AS missed;

INSERT INTO seed_event
SELECT 'Every-minute sync job', 'UP'::uptime_status, NULL, now() - interval '7 days', o.started_at + interval '90 seconds'
FROM seed_sync_outage o
UNION ALL
SELECT 'Every-minute sync job', 'DOWN'::uptime_status, 'Missed heartbeat', o.started_at + interval '90 seconds', o.ended_at
FROM seed_sync_outage o
UNION ALL
SELECT 'Every-minute sync job', 'UP'::uptime_status, NULL, o.ended_at, NULL
FROM seed_sync_outage o;

-- Nightly database backup: a heartbeat every night at 02:00-02:10, but 12 nights ago it ran late (missed at 03:05,
-- arrived at 04:10), and 5 nights ago it failed instead, so its incident lasted until the next night's heartbeat.
-- The monitor was disabled from 23 days ago at 09:00 until 17 days ago at 10:00, so the 6 nights in between have
-- nothing recorded, and the gap of the next night's heartbeat is measured from the resume
CREATE TEMP TABLE seed_backup_night ON COMMIT DROP AS
SELECT nights_ago,
       date_trunc('day', now()) - make_interval(days => nights_ago) + interval '2 hours'
           + make_interval(mins => (random() * 10)::int, secs => (random() * 59)::int) AS ran_at
FROM generate_series(0, 29) AS nights_ago;

INSERT INTO seed_heartbeat
SELECT 'Nightly database backup', 'HEARTBEAT'::push_heartbeat_type, NULL,
       CASE WHEN nights_ago = 12 THEN date_trunc('day', ran_at) + interval '4 hours 10 minutes' ELSE ran_at END
FROM seed_backup_night
WHERE nights_ago <> 5
  AND nights_ago NOT BETWEEN 17 AND 22
  AND ran_at < now();

INSERT INTO seed_heartbeat
SELECT 'Nightly database backup', 'PAUSED'::push_heartbeat_type, NULL,
       date_trunc('day', now()) - interval '23 days' + interval '9 hours'
UNION ALL
SELECT 'Nightly database backup', 'RESUMED'::push_heartbeat_type, NULL,
       date_trunc('day', now()) - interval '17 days' + interval '10 hours';

INSERT INTO seed_heartbeat
SELECT 'Nightly database backup', 'MISSED'::push_heartbeat_type, NULL, date_trunc('day', ran_at) + interval '3 hours 5 minutes'
FROM seed_backup_night
WHERE nights_ago = 12;

INSERT INTO seed_heartbeat
SELECT 'Nightly database backup', 'FAILURE'::push_heartbeat_type, 'pg_dump: error: connection to server at "db" (10.0.0.12), port 5432 failed: Connection refused',
       date_trunc('day', ran_at) + interval '2 hours 7 minutes'
FROM seed_backup_night
WHERE nights_ago = 5;

INSERT INTO seed_event
SELECT 'Nightly database backup', 'UP'::uptime_status, NULL, now() - interval '30 days',
       (SELECT created_at FROM seed_heartbeat WHERE monitor_name = 'Nightly database backup' AND type = 'MISSED')
UNION ALL
SELECT 'Nightly database backup', 'DOWN'::uptime_status, 'Missed heartbeat',
       (SELECT created_at FROM seed_heartbeat WHERE monitor_name = 'Nightly database backup' AND type = 'MISSED'),
       (SELECT date_trunc('day', ran_at) + interval '4 hours 10 minutes' FROM seed_backup_night WHERE nights_ago = 12)
UNION ALL
SELECT 'Nightly database backup', 'UP'::uptime_status, NULL,
       (SELECT date_trunc('day', ran_at) + interval '4 hours 10 minutes' FROM seed_backup_night WHERE nights_ago = 12),
       (SELECT created_at FROM seed_heartbeat WHERE monitor_name = 'Nightly database backup' AND type = 'FAILURE')
UNION ALL
SELECT 'Nightly database backup', 'DOWN'::uptime_status, 'pg_dump: error: connection to server at "db" (10.0.0.12), port 5432 failed: Connection refused',
       (SELECT created_at FROM seed_heartbeat WHERE monitor_name = 'Nightly database backup' AND type = 'FAILURE'),
       (SELECT ran_at FROM seed_backup_night WHERE nights_ago = 4)
UNION ALL
SELECT 'Nightly database backup', 'UP'::uptime_status, NULL, (SELECT ran_at FROM seed_backup_night WHERE nights_ago = 4), NULL;

-- Flaky export job: a signal in every 5 minutes, a single failure in every 37th of them (below the threshold of 3, so
-- no incident), and a streak of 3 failures 10 hours ago, which opened an incident until the next heartbeat
CREATE TEMP TABLE seed_export_slot ON COMMIT DROP AS
SELECT row_number() OVER (ORDER BY slot) AS slot_index, slot + make_interval(secs => random() * 20) AS signaled_at
FROM generate_series(date_trunc('minute', now() - interval '3 days'), now() - interval '2 minutes',
                     interval '5 minutes') AS slot;

CREATE TEMP TABLE seed_export_streak ON COMMIT DROP AS
SELECT min(slot_index) AS first_slot, min(slot_index) + 2 AS last_slot
FROM seed_export_slot
WHERE signaled_at >= now() - interval '10 hours';

INSERT INTO seed_heartbeat
SELECT 'Flaky export job',
       CASE WHEN is_failure THEN 'FAILURE' ELSE 'HEARTBEAT' END::push_heartbeat_type,
       CASE
           WHEN NOT is_failure THEN NULL
           WHEN s.slot_index BETWEEN streak.first_slot AND streak.last_slot THEN
               'Out of memory: the export was killed after 512 MB'
           WHEN slot_index % 111 = 0 THEN
               'Export failed: ' || repeat('upstream returned an unexpected payload, ', 5) || '... [REDACTED]'
           ELSE (ARRAY[
               'S3 upload failed: RequestTimeout (408)',
               'Export failed: deadlock detected while reading the orders table',
               'Out of memory: the export was killed after 512 MB',
               'Client signaled an explicit failure'
           ])[1 + (slot_index % 4)]
       END,
       signaled_at
FROM seed_export_slot s,
     seed_export_streak streak,
     LATERAL (SELECT s.slot_index % 37 = 0 OR s.slot_index BETWEEN streak.first_slot AND streak.last_slot
                 AS is_failure) f;

INSERT INTO seed_event
SELECT 'Flaky export job', 'UP'::uptime_status, NULL, now() - interval '3 days', s.signaled_at
FROM seed_export_slot s, seed_export_streak streak
WHERE s.slot_index = streak.last_slot
UNION ALL
SELECT 'Flaky export job', 'DOWN'::uptime_status, 'Out of memory: the export was killed after 512 MB', s.signaled_at, next.signaled_at
FROM seed_export_slot s, seed_export_slot next, seed_export_streak streak
WHERE s.slot_index = streak.last_slot
  AND next.slot_index = streak.last_slot + 1
UNION ALL
SELECT 'Flaky export job', 'UP'::uptime_status, NULL, next.signaled_at, NULL
FROM seed_export_slot next, seed_export_streak streak
WHERE next.slot_index = streak.last_slot + 1;

-- Stopped queue worker: a heartbeat in every 10 minutes until 5 hours ago, then a missed heartbeat in every 10 minutes,
-- from the end of the first interval and grace period on
CREATE TEMP TABLE seed_worker_stop ON COMMIT DROP AS
SELECT date_trunc('minute', now() - interval '5 hours') AS last_heartbeat;

INSERT INTO seed_heartbeat
SELECT 'Stopped queue worker', 'HEARTBEAT'::push_heartbeat_type, NULL, slot
FROM seed_worker_stop w,
     generate_series(w.last_heartbeat - interval '2 days', w.last_heartbeat, interval '10 minutes') AS slot;

INSERT INTO seed_heartbeat
SELECT 'Stopped queue worker', 'MISSED'::push_heartbeat_type, NULL, missed
FROM seed_worker_stop w,
     generate_series(w.last_heartbeat + interval '11 minutes', now(), interval '10 minutes') AS missed;

INSERT INTO seed_event
SELECT 'Stopped queue worker', 'UP'::uptime_status, NULL, w.last_heartbeat - interval '2 days', w.last_heartbeat + interval '11 minutes'
FROM seed_worker_stop w
UNION ALL
SELECT 'Stopped queue worker', 'DOWN'::uptime_status, 'Missed heartbeat', w.last_heartbeat + interval '11 minutes', NULL
FROM seed_worker_stop w;

-- Legacy job without history: up for a week, its heartbeats are not recorded
INSERT INTO seed_event VALUES ('Legacy job without history', 'UP'::uptime_status, NULL, now() - interval '7 days', NULL);

-- Hourly report job: resumed 4 days ago, then a heartbeat in every hour (a few minutes after the hour). Its pause
-- started 45 days ago, which is past the retention, but the cleaner of the app keeps the start of a pause that ended
-- within it, while everything older (e.g. its heartbeats before the pause) is deleted
CREATE TEMP TABLE seed_report_resume ON COMMIT DROP AS
SELECT date_trunc('hour', now() - interval '4 days') + interval '30 minutes' AS resumed_at;

INSERT INTO seed_heartbeat
SELECT 'Hourly report job', 'PAUSED'::push_heartbeat_type, NULL, date_trunc('hour', now() - interval '45 days')
UNION ALL
SELECT 'Hourly report job', 'RESUMED'::push_heartbeat_type, NULL, r.resumed_at
FROM seed_report_resume r;

INSERT INTO seed_heartbeat
SELECT 'Hourly report job', 'HEARTBEAT'::push_heartbeat_type, NULL, slot + make_interval(mins => (random() * 5)::int)
FROM seed_report_resume r,
     generate_series(date_trunc('hour', r.resumed_at) + interval '1 hour', now() - interval '5 minutes',
                     interval '1 hour') AS slot;

INSERT INTO seed_event
SELECT 'Hourly report job', 'UP'::uptime_status, NULL, r.resumed_at, NULL
FROM seed_report_resume r;

-- Partner API poller: a heartbeat in every 30 minutes for 20 days, except while it was paused, from 9 days ago until 18
-- hours ago, which reaches over the start of the 1 day and the 7 days periods
CREATE TEMP TABLE seed_poller_pause ON COMMIT DROP AS
SELECT date_trunc('minute', now() - interval '9 days') + interval '10 minutes' AS paused_at,
       date_trunc('minute', now() - interval '18 hours') + interval '5 minutes' AS resumed_at;

INSERT INTO seed_heartbeat
SELECT 'Partner API poller', 'HEARTBEAT'::push_heartbeat_type, NULL, slot + make_interval(secs => (random() * 20)::int)
FROM seed_poller_pause p,
     generate_series(date_trunc('hour', now() - interval '20 days'), now() - interval '1 minute',
                     interval '30 minutes') AS slot
WHERE slot < p.paused_at
   OR slot > p.resumed_at;

INSERT INTO seed_heartbeat
SELECT 'Partner API poller', 'PAUSED'::push_heartbeat_type, NULL, p.paused_at
FROM seed_poller_pause p
UNION ALL
SELECT 'Partner API poller', 'RESUMED'::push_heartbeat_type, NULL, p.resumed_at
FROM seed_poller_pause p;

INSERT INTO seed_event
SELECT 'Partner API poller', 'UP'::uptime_status, NULL, now() - interval '20 days', NULL;

INSERT INTO push_heartbeat_log (monitor_id, type, error, created_at)
SELECT m.id, h.type, h.error, h.created_at
FROM seed_heartbeat h
         JOIN push_monitor m ON m.name = h.monitor_name;

INSERT INTO push_uptime_event (monitor_id, status, error, started_at, ended_at, updated_at)
SELECT m.id, e.status, e.error, e.started_at, e.ended_at, coalesce(e.ended_at, now())
FROM seed_event e
         JOIN push_monitor m ON m.name = e.monitor_name;

-- The last heartbeat of a monitor is the newest one recorded, which the checks of the app go by
UPDATE push_monitor m
SET last_heartbeat = latest.created_at
FROM (SELECT monitor_name, max(created_at) AS created_at
      FROM seed_heartbeat
      WHERE type = 'HEARTBEAT'
      GROUP BY monitor_name) latest
WHERE m.name = latest.monitor_name;

UPDATE push_monitor
SET last_heartbeat = now() - interval '10 minutes'
WHERE name = 'Legacy job without history';

COMMIT;

SELECT m.id, m.name, m.client_secret, m.heartbeat_history_enabled,
       (SELECT count(*) FROM push_heartbeat_log l WHERE l.monitor_id = m.id) AS recorded_heartbeats
FROM push_monitor m
WHERE m.category = 'Heartbeat history demo'
ORDER BY m.id;
