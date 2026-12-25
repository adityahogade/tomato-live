package com.tomatolive.support.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties("app.support.ai")
public record SupportAiProperties(
		String apiKey,
		String model,
		URI baseUrl,
		Duration timeout) {
	public SupportAiProperties {
		model = model == null || model.isBlank() ? "gpt-4o-mini" : model;
		baseUrl = baseUrl == null
				? URI.create("https://api.openai.com/v1/chat/completions")
				: baseUrl;
		timeout = timeout == null ? Duration.ofSeconds(5) : timeout;
	}
}
