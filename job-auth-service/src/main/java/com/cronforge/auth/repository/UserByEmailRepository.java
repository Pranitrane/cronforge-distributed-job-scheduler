package com.cronforge.auth.repository;

import com.cronforge.auth.model.UserByEmail;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

public interface UserByEmailRepository extends ReactiveCassandraRepository<UserByEmail, String> {
}
