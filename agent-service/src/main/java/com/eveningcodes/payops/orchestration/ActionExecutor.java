package com.eveningcodes.payops.orchestration;

import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.tools.BusinessCalendar;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Simulated execution of the approved action. In a real bank this would call the payment engine, case-management and
 * messaging APIs (each behind its own approval and idempotency key). Here it only produces an audit sentence.
 */
public final class ActionExecutor {

    private ActionExecutor() {}

    public static String execute(PaymentCase c) {
        var r = c.resolution();
        var p = c.payment();
        if (r == null) {
            return "Nothing to execute";
        }
        return switch (r.action()) {
            case REQUEUE_NEXT_BUSINESS_DAY -> {
                LocalDate base = Instant.parse(p.submittedAt()).atZone(ZoneOffset.UTC).toLocalDate();
                yield "Requeued " + p.paymentId() + " for processing on " + BusinessCalendar.nextBusinessDay(base);
            }
            case CANCEL_DUPLICATE -> "Cancelled duplicate " + p.paymentId()
                    + (c.investigation() != null && c.investigation().hasDuplicate() ? " (original " + c.investigation().duplicateOf() + " already settled)" : "");
            case REQUEST_CUSTOMER_INFO -> "Sent information request to the originator for " + p.paymentId();
            case REPAIR_AND_RESUBMIT -> "Repaired and resubmitted " + p.paymentId();
            case RETURN_TO_ORIGINATOR -> "Returned funds of " + p.paymentId() + " to " + p.originatorAccount();
            case ESCALATE_COMPLIANCE -> "Held " + p.paymentId() + " and escalated to the Compliance queue";
            case REQUEST_LIMIT_OVERRIDE -> "Raised temporary limit override request for " + p.originatorAccount();
            case MANUAL_REVIEW -> "Assigned " + p.paymentId() + " to the manual review queue";
        };
    }
}
