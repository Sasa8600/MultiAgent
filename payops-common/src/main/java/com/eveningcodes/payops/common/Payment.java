package com.eveningcodes.payops.common;

import java.math.BigDecimal;

/** A failed (or settled) payment as it appears on the payment-exception feed. All data is synthetic. */
public record Payment(
        String paymentId,
        String channel,
        BigDecimal amount,
        String currency,
        String originatorName,
        String originatorAccount,
        String beneficiaryName,
        String beneficiaryAccount,
        String errorCode,
        String errorText,
        String remittanceInfo,
        String freeText,
        String submittedAt) {

    public static Payment fromRow(java.util.Map<String, String> r) {
        return new Payment(
                r.getOrDefault("paymentId", ""),
                r.getOrDefault("channel", ""),
                new BigDecimal(r.getOrDefault("amount", "0").isBlank() ? "0" : r.get("amount")),
                r.getOrDefault("currency", ""),
                r.getOrDefault("originatorName", ""),
                r.getOrDefault("originatorAccount", ""),
                r.getOrDefault("beneficiaryName", ""),
                r.getOrDefault("beneficiaryAccount", ""),
                r.getOrDefault("errorCode", ""),
                r.getOrDefault("errorText", ""),
                r.getOrDefault("remittanceInfo", ""),
                r.getOrDefault("freeText", ""),
                r.getOrDefault("submittedAt", ""));
    }
}
