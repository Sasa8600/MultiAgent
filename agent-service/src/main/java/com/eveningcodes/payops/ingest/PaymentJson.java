package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.common.Payment;
import java.math.BigDecimal;
import java.util.Map;

/** Wire format of the payment-exception events on the Kafka topic. */
public final class PaymentJson {

    private PaymentJson() {}

    public static String toJson(Payment p) {
        return "{"
                + f("paymentId", p.paymentId()) + ","
                + f("channel", p.channel()) + ","
                + "\"amount\":" + p.amount().toPlainString() + ","
                + f("currency", p.currency()) + ","
                + f("originatorName", p.originatorName()) + ","
                + f("originatorAccount", p.originatorAccount()) + ","
                + f("beneficiaryName", p.beneficiaryName()) + ","
                + f("beneficiaryAccount", p.beneficiaryAccount()) + ","
                + f("errorCode", p.errorCode()) + ","
                + f("errorText", p.errorText()) + ","
                + f("remittanceInfo", p.remittanceInfo()) + ","
                + f("freeText", p.freeText()) + ","
                + f("submittedAt", p.submittedAt())
                + "}";
    }

    public static Payment fromJson(String json) {
        Map<String, String> m = MiniJson.parseFlat(json);
        String amount = m.getOrDefault("amount", "0");
        return new Payment(
                m.getOrDefault("paymentId", ""), m.getOrDefault("channel", ""),
                new BigDecimal(amount.isBlank() ? "0" : amount), m.getOrDefault("currency", ""),
                m.getOrDefault("originatorName", ""), m.getOrDefault("originatorAccount", ""),
                m.getOrDefault("beneficiaryName", ""), m.getOrDefault("beneficiaryAccount", ""),
                m.getOrDefault("errorCode", ""), m.getOrDefault("errorText", ""),
                m.getOrDefault("remittanceInfo", ""), m.getOrDefault("freeText", ""), m.getOrDefault("submittedAt", ""));
    }

    private static String f(String k, String v) {
        return MiniJson.quote(k) + ":" + MiniJson.quote(v);
    }
}
