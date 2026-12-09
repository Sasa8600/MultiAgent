package com.eveningcodes.payops.orchestration;

import com.eveningcodes.payops.domain.NextStep;
import com.eveningcodes.payops.domain.PaymentCase;
import java.util.ArrayList;
import java.util.List;

/** Text snapshots of case progress, used as the supervisor's input and as context for later workers. */
public final class StateRenderer {

    private StateRenderer() {}

    public static String triage(PaymentCase c) {
        var t = c.triage();
        return t == null ? "TRIAGE: (not done)"
                : "TRIAGE: category=" + t.category() + ", severity=" + t.severity() + ", confidence=" + fmt(t.confidence()) + ", summary=" + t.summary();
    }

    public static String investigation(PaymentCase c) {
        var i = c.investigation();
        if (i == null) {
            return "INVESTIGATION: (not done)";
        }
        return "INVESTIGATION: sanctionsHit=" + i.sanctionsHit() + ", accountValid=" + i.accountValid()
                + ", accountStatus=" + i.accountStatus() + ", limitExceeded=" + i.limitExceeded()
                + ", duplicateOf=" + (i.hasDuplicate() ? i.duplicateOf() : "none") + ", confidence=" + fmt(i.confidence())
                + ", rootCause=" + i.rootCause() + ", evidence=" + String.join(" | ", i.evidence());
    }

    public static String compliance(PaymentCase c) {
        var k = c.compliance();
        return k == null ? "COMPLIANCE: (not done)"
                : "COMPLIANCE: verdict=" + k.verdict() + ", citedRules=" + String.join(",", k.citedRules()) + ", rationale=" + k.rationale();
    }

    public static String resolution(PaymentCase c) {
        var r = c.resolution();
        return r == null ? "RESOLUTION: (not done)"
                : "RESOLUTION: action=" + r.action() + ", confidence=" + fmt(r.confidence()) + ", steps=" + String.join(" | ", r.steps());
    }

    /** Everything the supervisor needs to pick the next step. */
    public static String forSupervisor(PaymentCase c, int stepsUsed, int maxSteps) {
        List<String> done = new ArrayList<>();
        for (NextStep s : new NextStep[] {NextStep.TRIAGE, NextStep.INVESTIGATE, NextStep.COMPLIANCE, NextStep.RESOLVE}) {
            if (c.has(s)) {
                done.add(s.name());
            }
        }
        return String.join("\n",
                "CASE_ID: " + c.id(),
                "AMOUNT: " + c.payment().amount().toPlainString() + " " + c.payment().currency(),
                "ERROR_CODE: " + c.payment().errorCode(),
                "INJECTION_FLAGGED: " + c.injectionFlagged(),
                "COMPLETED_STEPS: " + (done.isEmpty() ? "NONE" : String.join(",", done)),
                triage(c), investigation(c), compliance(c), resolution(c),
                "STEPS_USED: " + stepsUsed + " of " + maxSteps,
                "ALLOWED_NEXT: TRIAGE, INVESTIGATE, COMPLIANCE, RESOLVE, ESCALATE_HUMAN, FINISH");
    }

    private static String fmt(double d) {
        return String.format(java.util.Locale.ROOT, "%.2f", d);
    }
}
