package com.cronforge.scheduler.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.cassandra.core.mapping.Column;
import org.springframework.data.cassandra.core.mapping.PrimaryKey;
import org.springframework.data.cassandra.core.mapping.Table;

import java.time.Instant;

/**
 * Time-bucketed scheduling entry mapped to scheduler.task_schedule.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("task_schedule")
public class TaskSchedule {

    @PrimaryKey
    private TaskScheduleKey key;

    @Column("scheduled_at")
    private Instant scheduledAt;

    @Column("status")
    private JobStatus status;
}
