CREATE KEYSPACE IF NOT EXISTS scheduler
    WITH replication = {
        'class': 'SimpleStrategy',
        'replication_factor': 1
    };

-- Primary job definitions and current lifecycle state.
-- Access pattern: lookup/update by job_id (single-partition read/write).
CREATE TABLE IF NOT EXISTS scheduler.jobs (
    job_id uuid,
    name text,
    description text,
    job_type text,
    payload text,
    status text,
    scheduled_at timestamp,
    execution_bucket text,
    schedule_type text,
    interval_seconds int,
    cron_expression text,
    timezone text,
    max_retries int,
    retry_count int,
    created_at timestamp,
    updated_at timestamp,
    PRIMARY KEY ((job_id))
);

-- Time-bucketed index for finding due jobs without scanning the jobs table.
-- execution_bucket format (UTC): yyyy-MM-dd'T'HH:mm (e.g., 2026-12-29T12:45).
-- Access patterns:
--   1. Fetch all jobs due in a minute bucket (WHERE execution_bucket = ?)
--   2. Remove a specific job on cancel/reschedule/dispatch (WHERE execution_bucket = ? AND job_id = ?)
CREATE TABLE IF NOT EXISTS scheduler.task_schedule (
    execution_bucket text,
    job_id uuid,
    scheduled_at timestamp,
    status text,
    PRIMARY KEY ((execution_bucket), job_id)
);

-- Per-job execution attempt log, stored newest-first via timeuuid clustering order.
-- Access patterns:
--   1. Fetch execution history for a job (WHERE job_id = ? LIMIT ?)
--   2. Update a specific execution attempt (WHERE job_id = ? AND execution_id = ?)
CREATE TABLE IF NOT EXISTS scheduler.task_execution_history (
    job_id uuid,
    execution_id timeuuid,
    started_at timestamp,
    completed_at timestamp,
    status text,
    attempt_number int,
    result text,
    error_message text,
    PRIMARY KEY ((job_id), execution_id)
) WITH CLUSTERING ORDER BY (execution_id DESC);