CREATE KEYSPACE IF NOT EXISTS scheduler
    WITH replication = {
        'class': 'SimpleStrategy',
        'replication_factor': 1
    };

-- Primary job definitions and current lifecycle state.
-- Access pattern: lookup/update by job_id (single-partition read/write).
CREATE TABLE IF NOT EXISTS scheduler.jobs (
    job_id uuid,
    user_id uuid,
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

-- Authenticated user accounts (lookup by user_id).
CREATE TABLE IF NOT EXISTS scheduler.users (
    user_id uuid,
    email text,
    password_hash text,
    created_at timestamp,
    PRIMARY KEY ((user_id))
);

-- Email lookup table supporting atomic registration via INSERT ... IF NOT EXISTS.
CREATE TABLE IF NOT EXISTS scheduler.users_by_email (
    email text,
    user_id uuid,
    password_hash text,
    created_at timestamp,
    PRIMARY KEY ((email))
);

-- Stores SHA-256 hashes of opaque refresh tokens for rotation and revocation.
CREATE TABLE IF NOT EXISTS scheduler.refresh_tokens (
    token_hash text,
    user_id uuid,
    expires_at timestamp,
    revoked boolean,
    created_at timestamp,
    PRIMARY KEY ((token_hash))
);

-- Per-user job listing index ordered newest-first (powers GET /api/v1/jobs without scanning).
CREATE TABLE IF NOT EXISTS scheduler.jobs_by_user (
    user_id uuid,
    created_at timestamp,
    job_id uuid,
    PRIMARY KEY ((user_id), created_at, job_id)
) WITH CLUSTERING ORDER BY (created_at DESC, job_id DESC);