package com.tomatolive.auth.security;

import com.tomatolive.auth.service.DatabaseUserDetailsService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {
	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder(12);
	}

	@Bean
	AuthenticationManager authenticationManager(
			DatabaseUserDetailsService userDetailsService,
			PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
		provider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(provider);
	}

	@Bean
	SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			JwtUserAuthenticationConverter jwtAuthenticationConverter) throws Exception {
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint((request, response, exception) ->
								response.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
						.accessDeniedHandler((request, response, exception) ->
								response.setStatus(HttpServletResponse.SC_FORBIDDEN)))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(HttpMethod.GET, "/docs").permitAll()
						.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**")
						.permitAll()
						.requestMatchers(
								HttpMethod.POST,
								"/api/auth/register",
								"/api/auth/admin/register",
								"/api/auth/login")
						.permitAll()
						.requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/eval/actors").permitAll()
						.requestMatchers(HttpMethod.POST, "/api/support/ask")
						.hasAnyRole("CUSTOMER", "ADMIN")
						.requestMatchers(HttpMethod.POST, "/api/orders").hasRole("CUSTOMER")
						.requestMatchers(HttpMethod.GET, "/api/orders/*/track")
						.hasAnyRole("CUSTOMER", "RIDER", "RESTAURANT", "ADMIN")
						.requestMatchers(HttpMethod.POST, "/api/riders/*/location").hasRole("RIDER")
						.requestMatchers(HttpMethod.GET, "/api/riders/*/offers").hasRole("RIDER")
						.requestMatchers(HttpMethod.POST, "/api/riders/*/offers/*/accept").hasRole("RIDER")
						.requestMatchers(HttpMethod.POST, "/api/orders/*/status")
						.hasAnyRole("CUSTOMER", "RESTAURANT", "RIDER", "ADMIN")
						.requestMatchers("/api/admin/**").hasRole("ADMIN")
						.anyRequest().authenticated())
				.oauth2ResourceServer(resourceServer -> resourceServer
						.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
				.build();
	}
}
