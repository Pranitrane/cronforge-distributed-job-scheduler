package com.cronforge.auth.repository;

import com.cronforge.auth.model.User;
import org.springframework.data.cassandra.repository.ReactiveCassandraRepository;

import java.util.UUID;

public interface UserRepository extends ReactiveCassandraRepository<User, UUID> {
}
