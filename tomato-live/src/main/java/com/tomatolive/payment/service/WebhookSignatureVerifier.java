package com.tomatolive.payment.service;

import com.tomatolive.payment.config.PaymentWebhookProperties;
import com.tomatolive.payment.exception.PaymentWebhookException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class WebhookSignatureVerifier {
	private static final Pattern HEADER_PATTERN =
			Pattern.compile("^t=([0-9]+),v1=([0-9a-fA-F]{64})$");
	private static final String HMAC_ALGORITHM = "HmacSHA256";

	private final PaymentWebhookProperties properties;

	public WebhookSignatureVerifier(PaymentWebhookProperties properties) {
		this.properties = properties;
	}

	public void verifyOrThrow(String signatureHeader, byte[] rawRequestBody) {
		Matcher matcher = signatureHeader == null
				? null
				: HEADER_PATTERN.matcher(signatureHeader);
		if (matcher == null || !matcher.matches() || rawRequestBody == null) {
			throw invalidSignature();
		}

		byte[] suppliedSignature;
		Instant signedAt;
		try {
			suppliedSignature = HexFormat.of().parseHex(matcher.group(2));
			signedAt = Instant.ofEpochSecond(Long.parseLong(matcher.group(1)));
		} catch (IllegalArgumentException | DateTimeException exception) {
			throw invalidSignature();
		}
		if (!isFresh(signedAt, Instant.now(), properties.tolerance())) {
			throw invalidSignature();
		}

		byte[] expectedSignature = calculateSignature(
				matcher.group(1), rawRequestBody, properties.secret());
		if (!MessageDigest.isEqual(expectedSignature, suppliedSignature)) {
			throw invalidSignature();
		}
	}

	private boolean isFresh(Instant signedAt, Instant now, Duration tolerance) {
		Duration difference = Duration.between(signedAt, now);
		return difference.compareTo(tolerance) <= 0
				&& difference.compareTo(tolerance.negated()) >= 0;
	}

	private byte[] calculateSignature(String timestamp, byte[] rawBody, String secret) {
		try {
			Mac mac = Mac.getInstance(HMAC_ALGORITHM);
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
			mac.update(timestamp.getBytes(StandardCharsets.US_ASCII));
			mac.update((byte) '.');
			mac.update(rawBody);
			return mac.doFinal();
		} catch (GeneralSecurityException exception) {
			throw new IllegalStateException("HMAC-SHA256 is unavailable.", exception);
		}
	}

	private PaymentWebhookException invalidSignature() {
		return new PaymentWebhookException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature.");
	}
}
