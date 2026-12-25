package com.tomatolive.payment.service;

import com.tomatolive.payment.config.PaymentWebhookProperties;
import com.tomatolive.payment.exception.PaymentWebhookException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookSignatureVerifierTests {
	private final String secret = UUID.randomUUID().toString();
	private WebhookSignatureVerifier verifier;

	@BeforeEach
	void setUp() {
		verifier = new WebhookSignatureVerifier(
				new PaymentWebhookProperties(secret, Duration.ofMinutes(5)));
	}

	@Test
	void acceptsHmacForTheExactRawBodyAndTimestamp() {
		byte[] body = "{\"type\":\"payment.succeeded\"}".getBytes(StandardCharsets.UTF_8);
		String header = signatureHeader(Instant.now().getEpochSecond(), body, secret);

		assertThatCode(() -> verifier.verifyOrThrow(header, body)).doesNotThrowAnyException();
	}

	@Test
	void rejectsMissingSignature() {
		assertInvalid(null, "{}".getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void rejectsMalformedSignatureHeader() {
		assertInvalid("t=not-a-timestamp,v1=abcd", "{}".getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void rejectsIncorrectSignature() {
		byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
		String header = "t=" + Instant.now().getEpochSecond() + ",v1=" + "0".repeat(64);

		assertInvalid(header, body);
	}

	@Test
	void rejectsSignatureWhenRawBodyBytesHaveChanged() {
		byte[] signedBody = "{\"amount\":50000}".getBytes(StandardCharsets.UTF_8);
		byte[] changedBody = "{\"amount\":50000 }".getBytes(StandardCharsets.UTF_8);
		String header = signatureHeader(Instant.now().getEpochSecond(), signedBody, secret);

		assertInvalid(header, changedBody);
	}

	@Test
	void rejectsExpiredTimestamp() {
		byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
		String header = signatureHeader(Instant.now().minusSeconds(301).getEpochSecond(), body, secret);

		assertInvalid(header, body);
	}

	@Test
	void rejectsFutureTimestampOutsideTolerance() {
		byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
		String header = signatureHeader(Instant.now().plusSeconds(301).getEpochSecond(), body, secret);

		assertInvalid(header, body);
	}

	private void assertInvalid(String header, byte[] body) {
		assertThatThrownBy(() -> verifier.verifyOrThrow(header, body))
				.isInstanceOf(PaymentWebhookException.class)
				.satisfies(exception -> assertThat(((PaymentWebhookException) exception).getStatus())
						.isEqualTo(HttpStatus.UNAUTHORIZED));
	}

	private String signatureHeader(long timestamp, byte[] body, String signingSecret) {
		String timestampText = Long.toString(timestamp);
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(
					signingSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			mac.update(timestampText.getBytes(StandardCharsets.US_ASCII));
			mac.update((byte) '.');
			mac.update(body);
			return "t=" + timestampText + ",v1=" + HexFormat.of().formatHex(mac.doFinal());
		} catch (java.security.GeneralSecurityException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
