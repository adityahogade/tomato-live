package com.tomatolive.payment.dto;

import java.util.UUID;

public record PaymentWebhookData(UUID order_id, Long amount) {
}
