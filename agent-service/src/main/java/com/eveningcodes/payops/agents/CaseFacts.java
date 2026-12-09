package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.guard.PiiMasker;

/** Renders cases as stable KEY: value text for the agents. Free text is PII-masked here, once, for every agent. */
public final class CaseFacts {

    private CaseFacts() {}

    public static String render(PaymentCase c) {
        Payment p = c.payment();
        return String.join("\n",
                "CASE_ID: " + c.id(),
                "PAYMENT_ID: " + p.paymentId(),
                "CHANNEL: " + p.channel(),
                "AMOUNT: " + p.amount().toPlainString() + " " + p.currency(),
                "SUBMITTED_AT: " + p.submittedAt(),
                "ERROR_CODE: " + p.errorCode(),
                "ERROR_TEXT: " + p.errorText(),
                "ORIGINATOR: " + p.originatorName() + " (" + p.originatorAccount() + ")",
                "BENEFICIARY: " + p.beneficiaryName() + " (" + p.beneficiaryAccount() + ")",
                "REMITTANCE_INFO: " + (p.remittanceInfo().isBlank() ? "(none)" : p.remittanceInfo()),
                "FREE_TEXT: " + PiiMasker.mask(p.freeText()));
    }
}
