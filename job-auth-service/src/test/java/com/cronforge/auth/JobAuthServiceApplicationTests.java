package com.cronforge.auth;

import com.cronforge.auth.repository.RefreshTokenRepository;
import com.cronforge.auth.repository.UserByEmailRepository;
import com.cronforge.auth.repository.UserRepository;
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
class JobAuthServiceApplicationTests {

	@MockitoBean
	private CqlSession cqlSession;

	@MockitoBean
	private UserRepository userRepository;

	@MockitoBean
	private UserByEmailRepository userByEmailRepository;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@Test
	void contextLoads() {
	}

}
