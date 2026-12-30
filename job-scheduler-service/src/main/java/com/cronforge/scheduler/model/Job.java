package com.cronforge.scheduler.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.cassandra.core.mapping.Column;
import org.springframework.data.cassandra.core.mapping.PrimaryKey;
import org.springframework.data.cassandra.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Primary job definition and current lifecycle state mapped to scheduler.jobs.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("jobs")
public class Job {

    @PrimaryKey("job_id")
    private UUID jobId;

    @Column("user_id")
    private UUID userId;

    @Column("name")
    private String name;

    @Column("description")
    private String description;

    @Column("job_type")
    private JobType jobType;

    @Column("payload")
    private String payload;

    @Column("status")
    private JobStatus status;

    @Column("scheduled_at")
    private Instant scheduledAt;

    @Column("execution_bucket")
    private String executionBucket;

    @Column("schedule_type")
    private ScheduleType scheduleType;

    @Column("interval_seconds")
    private Integer intervalSeconds;

    @Column("cron_expression")
    private String cronExpression;

    @Column("timezone")
    private String timezone;

    @Column("max_retries")
    private int maxRetries;

    @Column("retry_count")
    private int retryCount;

    @Column("created_at")
    private Instant createdAt;

    @Column("updated_at")
    private Instant updatedAt;
}
