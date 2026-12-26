package com.tomatolive.auth.repository;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
	Optional<User> findByEmail(String email);

	boolean existsByEmail(String email);

	boolean existsByRole(UserRole role);
}
