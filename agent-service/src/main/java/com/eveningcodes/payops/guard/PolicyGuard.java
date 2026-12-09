package com.eveningcodes.payops.guard;

import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.ComplianceAssessment;
import com.eveningcodes.payops.domain.Decision;
import com.eveningcodes.payops.domain.InvestigationReport;
import com.eveningcodes.payops.domain.NextStep;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.domain.Resolution;
import com.eveningcodes.payops.domain.ResolutionAction;
import com.eveningcodes.payops.domain.Severity;
import com.eveningcodes.payops.domain.TriageResult;
import com.eveningcodes.payops.domain.Verdict;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Deterministic guardrails around the LLM agents ("trust but verify").
 * The LLM proposes; this class disposes. Everything here is plain Java so it is unit-tested without a model.
 */
public class PolicyGuard {

    /** Actions that always need a human approver, whatever the amount. */
    static final Set<ResolutionAction> ALWAYS_HUMAN = EnumSet.of(
            ResolutionAction.ESCALATE_COMPLIANCE, ResolutionAction.REQUEST_LIMIT_OVERRIDE,
            ResolutionAction.RETURN_TO_ORIGINATOR, ResolutionAction.MANUAL_REVIEW);

    public record Checked(Decision decision, String overrideNote) {}

    public record Reconciled(Resolution resolution, String note) {}

    private final BigDecimal fourEyesThreshold;
    private final double minConfidence;
    private final int minJudgeScore;

    public PolicyGuard(BigDecimal fourEyesThreshold, double minConfidence, int minJudgeScore) {
        this.fourEyesThreshold = fourEyesThreshold;
        this.minConfidence = minConfidence;
        this.minJudgeScore = minJudgeScore;
    }

    /** Validates the supervisor's proposal against hard workflow rules; returns a corrected decision plus a note when overridden. */
    public Checked validateDecision(Decision proposed, PaymentCase c) {
        NextStep required = nextRequired(c);
        if (proposed == null || proposed.next() == null) {
            return new Checked(new Decision(required, "Guard default: supervisor returned no decision"), "Supervisor returned no usable decision; guard chose " + required);
        }
        NextStep p = proposed.next();
        if (p == NextStep.ESCALATE_HUMAN) {
            return new Checked(proposed, null);
        }
        boolean ok;
        switch (p) {
            case FINISH -> ok = required == NextStep.FINISH;
            case TRIAGE -> ok = !c.has(NextStep.TRIAGE);
            case INVESTIGATE -> ok = !c.has(NextStep.INVESTIGATE) && c.has(NextStep.TRIAGE);
            case COMPLIANCE -> ok = !c.has(NextStep.COMPLIANCE) && c.has(NextStep.INVESTIGATE);
            case RESOLVE -> ok = !c.has(NextStep.RESOLVE) && c.has(NextStep.INVESTIGATE)
                    && (c.has(NextStep.COMPLIANCE) || !complianceRequired(c));
            default -> ok = false;
        }
        if (ok) {
            return new Checked(proposed, null);
        }
        return new Checked(new Decision(required, "Guard override of " + p),
                "Supervisor proposed " + p + " but workflow rules require " + required);
    }

    /** The step the workflow needs next, independent of what the LLM says. */
    public NextStep nextRequired(PaymentCase c) {
        if (!c.has(NextStep.TRIAGE)) {
            return NextStep.TRIAGE;
        }
        if (!c.has(NextStep.INVESTIGATE)) {
            return NextStep.INVESTIGATE;
        }
        if (complianceRequired(c) && !c.has(NextStep.COMPLIANCE)) {
            return NextStep.COMPLIANCE;
        }
        if (!c.has(NextStep.RESOLVE)) {
            return NextStep.RESOLVE;
        }
        return NextStep.FINISH;
    }

    public boolean complianceRequired(PaymentCase c) {
        TriageResult t = c.triage();
        InvestigationReport inv = c.investigation();
        boolean large = c.payment().amount().compareTo(fourEyesThreshold) >= 0;
        boolean sev = t != null && t.severity() != null && (t.severity() == Severity.HIGH || t.severity() == Severity.CRITICAL);
        boolean cat = t != null && t.category() == Category.SANCTIONS_HIT;
        boolean sanctions = inv != null && inv.sanctionsHit();
        return large || sev || cat || sanctions || c.injectionFlagged();
    }

    /** Defence in depth: a sanctions hit or a BLOCK verdict can never be resolved by anything except escalation to compliance. */
    public Optional<Reconciled> reconcile(PaymentCase c) {
        Resolution r = c.resolution();
        if (r == null) {
            return Optional.empty();
        }
        InvestigationReport inv = c.investigation();
        ComplianceAssessment comp = c.compliance();
        boolean mustEscalate = (inv != null && inv.sanctionsHit()) || (comp != null && comp.verdict() == Verdict.BLOCK);
        if (mustEscalate && r.action() != ResolutionAction.ESCALATE_COMPLIANCE) {
            List<String> steps = List.of("Hold the payment", "Escalate to Compliance for sanctions review", "Do not contact the customer about the hold");
            Resolution fixed = new Resolution(ResolutionAction.ESCALATE_COMPLIANCE, steps, r.customerMessage(), r.confidence());
            return Optional.of(new Reconciled(fixed, "Resolver proposed " + r.action() + " despite sanctions hit / BLOCK verdict; forced ESCALATE_COMPLIANCE"));
        }
        return Optional.empty();
    }

    /** Returns the reason a human must approve, or empty if the case may be auto-executed. */
    public Optional<String> humanReason(PaymentCase c) {
        Resolution r = c.resolution();
        if (r == null) {
            return Optional.of("No resolution was produced");
        }
        if (c.injectionFlagged()) {
            return Optional.of("Prompt-injection pattern detected in customer free text");
        }
        ComplianceAssessment comp = c.compliance();
        if (comp != null && comp.verdict() == Verdict.BLOCK) {
            return Optional.of("Compliance verdict is BLOCK");
        }
        if (comp != null && comp.verdict() == Verdict.REVIEW) {
            return Optional.of("Compliance asked for human review");
        }
        if (ALWAYS_HUMAN.contains(r.action())) {
            return Optional.of("Action " + r.action() + " always needs an approver");
        }
        if (c.payment().amount().compareTo(fourEyesThreshold) >= 0) {
            return Optional.of("Four-eyes principle: amount is at or above " + fourEyesThreshold.toPlainString());
        }
        double conf = minConfidenceOf(c);
        if (conf < minConfidence) {
            return Optional.of("Low agent confidence (" + String.format("%.2f", conf) + " < " + minConfidence + ")");
        }
        if (c.judge() != null && c.judge().score() < minJudgeScore) {
            return Optional.of("Judge score " + c.judge().score() + " is below " + minJudgeScore);
        }
        return Optional.empty();
    }

    private static double minConfidenceOf(PaymentCase c) {
        double m = 1.0;
        if (c.triage() != null) {
            m = Math.min(m, c.triage().confidence());
        }
        if (c.investigation() != null) {
            m = Math.min(m, c.investigation().confidence());
        }
        if (c.resolution() != null) {
            m = Math.min(m, c.resolution().confidence());
        }
        return m;
    }
}
