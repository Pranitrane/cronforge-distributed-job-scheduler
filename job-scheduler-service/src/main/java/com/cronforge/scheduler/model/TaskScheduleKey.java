package com.cronforge.scheduler.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.cassandra.core.cql.Ordering;
import org.springframework.data.cassandra.core.cql.PrimaryKeyType;
import org.springframework.data.cassandra.core.mapping.PrimaryKeyClass;
import org.springframework.data.cassandra.core.mapping.PrimaryKeyColumn;

import java.io.Serializable;
import java.util.UUID;

/**
 * Composite primary key for scheduler.task_schedule.
 * Partitioned by UTC minute bucket so due-job polling hits a single partition.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@PrimaryKeyClass
public class TaskScheduleKey implements Serializable {

    @PrimaryKeyColumn(name = "execution_bucket", ordinal = 0, type = PrimaryKeyType.PARTITIONED)
    private String executionBucket;

    @PrimaryKeyColumn(name = "job_id", ordinal = 1, type = PrimaryKeyType.CLUSTERED, ordering = Ordering.ASCENDING)
    private UUID jobId;
}
