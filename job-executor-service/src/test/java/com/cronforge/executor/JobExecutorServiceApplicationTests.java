package com.cronforge.executor;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = """
		cronforge.executor.listener-enabled=false
		spring.autoconfigure.exclude=\
		org.springframework.boot.cassandra.autoconfigure.CassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraReactiveRepositoriesAutoConfiguration,\
		org.springframework.boot.data.cassandra.autoconfigure.DataCassandraRepositoriesAutoConfiguration""")
class JobExecutorServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
