package com.cronforge.scheduler;

import com.datastax.oss.driver.api.core.CqlSession;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = """
		spring.autoconfigure.exclude=\
		org.springframework.boot.cassandra.autoconfigure.CassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveRepositoriesAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraRepositoriesAutoConfiguration""")
class JobSchedulerServiceApplicationTests {

	@MockitoBean
	private CqlSession cqlSession;

	@Test
	void contextLoads() {
	}

}
