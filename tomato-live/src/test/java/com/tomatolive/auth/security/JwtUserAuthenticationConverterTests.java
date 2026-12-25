package com.tomatolive.auth.security;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtUserAuthenticationConverterTests {
	@Mock
	private UserRepository userRepository;

	@Test
	void mapsCurrentDatabaseRoleToRoleAuthority() {
		User user = user(UserRole.ADMIN, true);
		when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

		var authentication = new JwtUserAuthenticationConverter(userRepository)
				.convert(jwt(user.getId()));

		assertThat(authentication.getName()).isEqualTo(user.getEmail());
		assertThat(authentication.getAuthorities())
				.extracting("authority")
				.containsExactly("ROLE_ADMIN");
	}

	@Test
	void rejectsInactiveOrMissingUsersForExistingTokens() {
		User inactive = user(UserRole.CUSTOMER, false);
		when(userRepository.findById(inactive.getId())).thenReturn(Optional.of(inactive));

		assertThatThrownBy(() -> new JwtUserAuthenticationConverter(userRepository)
				.convert(jwt(inactive.getId())))
				.isInstanceOf(InvalidBearerTokenException.class);
	}

	private User user(UserRole role, boolean active) {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("user@example.com");
		user.setRole(role);
		user.setActive(active);
		return user;
	}

	private Jwt jwt(UUID userId) {
		Instant now = Instant.now();
		return Jwt.withTokenValue("test-token")
				.header("alg", "HS256")
				.subject(userId.toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(900))
				.build();
	}
}
