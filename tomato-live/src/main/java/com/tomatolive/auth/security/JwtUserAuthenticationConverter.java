package com.tomatolive.auth.security;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtUserAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
	private final UserRepository userRepository;

	@Override
	public AbstractAuthenticationToken convert(Jwt jwt) {
		UUID userId;
		try {
			userId = UUID.fromString(jwt.getSubject());
		} catch (IllegalArgumentException exception) {
			throw new InvalidBearerTokenException("Invalid bearer token.");
		}

		User user = userRepository.findById(userId)
				.filter(account -> Boolean.TRUE.equals(account.getActive()))
				.orElseThrow(() -> new InvalidBearerTokenException("Invalid bearer token."));
		return new JwtAuthenticationToken(
				jwt,
				java.util.List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())),
				user.getEmail());
	}
}
