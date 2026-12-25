package com.tomatolive.payment.dto;

public record PaymentWebhookRequest(String id, String type, PaymentWebhookData data) {
}
