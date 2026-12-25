package com.tomatolive.auth.service;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseUserDetailsServiceTests {
	@Mock
	private UserRepository userRepository;

	@Test
	void mapsRoleAndDisabledStateFromUserRecord() {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("rider@example.com");
		user.setPasswordHash("bcrypt-hash");
		user.setRole(UserRole.RIDER);
		user.setActive(false);
		when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

		UserDetails details = new DatabaseUserDetailsService(userRepository)
				.loadUserByUsername(user.getEmail());

		assertThat(details.isEnabled()).isFalse();
		assertThat(details.getAuthorities())
				.extracting("authority")
				.containsExactly("ROLE_RIDER");
		assertThat(details.getPassword()).isEqualTo("bcrypt-hash");
	}
}
