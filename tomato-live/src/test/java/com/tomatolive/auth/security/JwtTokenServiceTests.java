package com.tomatolive.auth.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.service.JwtTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTests {
	private static final String ISSUER = "tomato-live";
	private static final String TEST_SECRET = "test-only-signing-secret-with-32-bytes-minimum";

	private JwtEncoder encoder;
	private JwtDecoder decoder;
	private JwtTokenService tokenService;

	@BeforeEach
	void setUp() {
		SecretKey key = new SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		encoder = new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(new ImmutableSecret<>(key));
		decoder = new JwtConfiguration().jwtDecoder(key, ISSUER);
		tokenService = new JwtTokenService(encoder);
		ReflectionTestUtils.setField(tokenService, "issuer", ISSUER);
		ReflectionTestUtils.setField(tokenService, "expirationSeconds", 900L);
	}

	@Test
	void issuesSignedJwtWithExpiryAndExpectedClaims() {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("customer@example.com");
		user.setRole(UserRole.CUSTOMER);

		JwtTokenService.IssuedAccessToken issued = tokenService.issue(user);
		Jwt decoded = decoder.decode(issued.value());

		assertThat(issued.expiresInSeconds()).isEqualTo(900);
		assertThat(decoded.getClaimAsString("iss")).isEqualTo(ISSUER);
		assertThat(decoded.getSubject()).isEqualTo(user.getId().toString());
		assertThat(decoded.getClaimAsString("email")).isEqualTo(user.getEmail());
		assertThat(decoded.getClaimAsString("role")).isEqualTo("CUSTOMER");
		assertThat(decoded.getExpiresAt()).isAfter(Instant.now());
	}

	@Test
	void issuesAdminRoleClaimForAdminUsers() {
		User admin = new User();
		admin.setId(UUID.randomUUID());
		admin.setEmail("admin@example.com");
		admin.setRole(UserRole.ADMIN);

		Jwt decoded = decoder.decode(tokenService.issue(admin).value());

		assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");
	}

	@Test
	void decoderRejectsExpiredTokens() {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer(ISSUER)
				.subject(UUID.randomUUID().toString())
				.issuedAt(now.minusSeconds(120))
				.expiresAt(now.minusSeconds(60))
				.build();
		String expiredToken = encoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

		assertThatThrownBy(() -> decoder.decode(expiredToken))
				.isInstanceOf(JwtException.class);
	}

	@Test
	void decoderRejectsTokensSignedWithAnotherKey() {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("customer@example.com");
		user.setRole(UserRole.CUSTOMER);
		String token = tokenService.issue(user).value();

		SecretKey differentKey = new SecretKeySpec(
				"another-test-only-signing-key-with-32-bytes".getBytes(StandardCharsets.UTF_8),
				"HmacSHA256");
		var differentKeyDecoder = new JwtConfiguration().jwtDecoder(differentKey, ISSUER);

		assertThatThrownBy(() -> differentKeyDecoder.decode(token))
				.isInstanceOf(JwtException.class);
	}
}
