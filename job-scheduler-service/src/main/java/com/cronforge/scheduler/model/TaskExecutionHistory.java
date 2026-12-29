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
 * Individual execution attempt record mapped to scheduler.task_execution_history.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("task_execution_history")
public class TaskExecutionHistory {

    @PrimaryKey
    private TaskExecutionHistoryKey key;

    @Column("started_at")
    private Instant startedAt;

    @Column("completed_at")
    private Instant completedAt;

    @Column("status")
    private JobStatus status;

    @Column("attempt_number")
    private int attemptNumber;

    @Column("result")
    private String result;

    @Column("error_message")
    private String errorMessage;
}
