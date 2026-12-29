package com.cronforge.executor;

import com.cronforge.executor.repository.JobRepository;
import com.cronforge.executor.repository.TaskExecutionHistoryRepository;
import com.cronforge.executor.repository.TaskScheduleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = """
		cronforge.executor.listener-enabled=false
		spring.autoconfigure.exclude=\
		org.springframework.boot.cassandra.autoconfigure.CassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveRepositoriesAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraRepositoriesAutoConfiguration""")
class JobExecutorServiceApplicationTests {

	@MockitoBean
	private JobRepository jobRepository;

	@MockitoBean
	private TaskScheduleRepository taskScheduleRepository;

	@MockitoBean
	private TaskExecutionHistoryRepository taskExecutionHistoryRepository;

	@Test
	void contextLoads() {
	}

}
