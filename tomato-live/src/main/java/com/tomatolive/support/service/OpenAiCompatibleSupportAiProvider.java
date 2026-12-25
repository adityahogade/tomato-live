package com.tomatolive.support.service;

import com.tomatolive.support.config.SupportAiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OpenAiCompatibleSupportAiProvider implements SupportAiProvider {
	private static final String SYSTEM_PROMPT = """
			Classify the customer's support question into exactly one topic:
			ORDER_STATUS, RIDER_LOCATION, ASSIGNMENT, PAYMENT, TIMELINE, DELAY, GENERAL.
			Return only the topic token. You are classifying intent only; do not answer
			the customer's question and do not infer any order facts.
			""";
	private static final String SENSITIVE_TEXT = "(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}|"
			+ "\\b[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\\b";

	private final SupportAiProperties properties;
	private final JsonMapper jsonMapper;

	@Override
	public SupportTopic classify(String question) {
		if (properties.apiKey() == null || properties.apiKey().isBlank()) {
			throw new SupportAiProviderException("Support AI is not configured.");
		}

		String sanitizedQuestion = question.replaceAll(SENSITIVE_TEXT, "[redacted]");
		Map<String, Object> requestBody = Map.of(
				"model", properties.model(),
				"temperature", 0,
				"messages", List.of(
						Map.of("role", "system", "content", SYSTEM_PROMPT),
						Map.of("role", "user", "content", sanitizedQuestion)));
		try {
			byte[] body = jsonMapper.writeValueAsBytes(requestBody);
			HttpRequest request = HttpRequest.newBuilder(properties.baseUrl())
					.timeout(properties.timeout())
					.header("Authorization", "Bearer " + properties.apiKey())
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofByteArray(body))
					.build();
			HttpResponse<String> response = HttpClient.newBuilder()
					.connectTimeout(properties.timeout())
					.build()
					.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new SupportAiProviderException(
						"Support AI provider returned an unsuccessful response.");
			}

			JsonNode contentNode = jsonMapper.readTree(response.body())
					.path("choices").path(0).path("message").path("content");
			if (!contentNode.isTextual()) {
				throw new SupportAiProviderException(
						"Support AI provider response did not contain a topic.");
			}
			return SupportTopic.valueOf(contentNode.asString().trim());
		} catch (JacksonException exception) {
			throw new SupportAiProviderException(
					"Support AI provider response could not be processed.", exception);
		} catch (IOException exception) {
			throw new SupportAiProviderException("Support AI provider request failed.", exception);
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new SupportAiProviderException(
					"Support AI provider request was interrupted.", exception);
		} catch (IllegalArgumentException exception) {
			throw new SupportAiProviderException(
					"Support AI provider returned an unsupported topic.", exception);
		}
	}
}
