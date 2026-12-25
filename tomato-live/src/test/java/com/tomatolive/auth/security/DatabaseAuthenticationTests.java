package com.tomatolive.auth.security;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseAuthenticationTests {
	@Mock
	private UserRepository userRepository;

	@Test
	void verifiesBcryptPasswordsAndRejectsWrongPasswordOrInactiveUser() {
		PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("customer@example.com");
		user.setPasswordHash(passwordEncoder.encode("SensiblePass123"));
		user.setRole(UserRole.CUSTOMER);
		user.setActive(true);
		when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));

		DatabaseUserDetailsService userDetailsService = new DatabaseUserDetailsService(userRepository);
		AuthenticationManager authenticationManager = new SecurityConfiguration()
				.authenticationManager(userDetailsService, passwordEncoder);

		assertThat(authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(user.getEmail(), "SensiblePass123"))
				.isAuthenticated()).isTrue();
		assertThatThrownBy(() -> authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(user.getEmail(), "wrong-password")))
				.isInstanceOf(BadCredentialsException.class);

		user.setActive(false);
		assertThatThrownBy(() -> authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(user.getEmail(), "SensiblePass123")))
				.isInstanceOf(DisabledException.class);
	}
}
