package com.cronforge.scheduler.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.cassandra.core.mapping.PrimaryKey;
import org.springframework.data.cassandra.core.mapping.Table;

/**
 * Per-user job listing index mapped to scheduler.jobs_by_user.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("jobs_by_user")
public class JobByUser {

    @PrimaryKey
    private JobByUserKey key;
}
