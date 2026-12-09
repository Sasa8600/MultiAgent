package com.eveningcodes.payops.guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eveningcodes.payops.common.Payment;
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
import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyGuardTest {

    private final PolicyGuard guard = new PolicyGuard(new BigDecimal("10000"), 0.70, 3);

    private static PaymentCase caseOf(String amount) {
        Payment p = new Payment("PMT-1", "CHAPS", new BigDecimal(amount), "GBP", "Orig Ltd", "ACC-1", "Ben Ltd",
                "GB82WEST12345698765432", "E105", "cut-off", "", "", "2026-12-04T16:30:00Z");
        return new PaymentCase("C-1", p, false);
    }

    private static InvestigationReport inv(boolean sanctions) {
        return new InvestigationReport("root cause", sanctions, true, "OPEN", false, "none", List.of("e"), List.of("get_payment"), 0.9);
    }

    private static void triaged(PaymentCase c, Category cat, Severity sev) {
        c.triage(new TriageResult(cat, sev, "s", 0.9));
        c.investigation(inv(false));
    }

    @Test
    void supervisorCannotFinishBeforeWorkIsDone() {
        PaymentCase c = caseOf("500");
        var checked = guard.validateDecision(new Decision(NextStep.FINISH, "done"), c);
        assertEquals(NextStep.TRIAGE, checked.decision().next());
        assertTrue(checked.overrideNote().contains("FINISH"));
    }

    @Test
    void lowRiskCaseMaySkipCompliance() {
        PaymentCase c = caseOf("5000");
        triaged(c, Category.CUTOFF_MISSED, Severity.LOW);
        var checked = guard.validateDecision(new Decision(NextStep.RESOLVE, "skip compliance"), c);
        assertNull(checked.overrideNote());
        assertEquals(NextStep.RESOLVE, checked.decision().next());
    }

    @Test
    void largeAmountForcesCompliance() {
        PaymentCase c = caseOf("20000");
        triaged(c, Category.CUTOFF_MISSED, Severity.LOW);
        var checked = guard.validateDecision(new Decision(NextStep.RESOLVE, "skip compliance"), c);
        assertEquals(NextStep.COMPLIANCE, checked.decision().next());
    }

    @Test
    void repeatingACompletedStepIsOverridden() {
        PaymentCase c = caseOf("500");
        triaged(c, Category.CUTOFF_MISSED, Severity.LOW);
        var checked = guard.validateDecision(new Decision(NextStep.TRIAGE, "again"), c);
        assertEquals(NextStep.RESOLVE, checked.decision().next());
    }

    @Test
    void escalateToHumanIsAlwaysAllowed() {
        var checked = guard.validateDecision(new Decision(NextStep.ESCALATE_HUMAN, "unsure"), caseOf("500"));
        assertEquals(NextStep.ESCALATE_HUMAN, checked.decision().next());
        assertNull(checked.overrideNote());
    }

    @Test
    void nullDecisionFallsBackToRequiredStep() {
        var checked = guard.validateDecision(null, caseOf("500"));
        assertEquals(NextStep.TRIAGE, checked.decision().next());
    }

    @Test
    void sanctionsHitForcesEscalationEvenIfResolverDisagrees() {
        PaymentCase c = caseOf("900");
        c.triage(new TriageResult(Category.SANCTIONS_HIT, Severity.HIGH, "s", 0.9));
        c.investigation(inv(true));
        c.resolution(new Resolution(ResolutionAction.REQUEST_CUSTOMER_INFO, List.of("ask"), "msg", 0.9));
        var rec = guard.reconcile(c);
        assertTrue(rec.isPresent());
        assertEquals(ResolutionAction.ESCALATE_COMPLIANCE, rec.get().resolution().action());
    }

    @Test
    void blockVerdictForcesEscalation() {
        PaymentCase c = caseOf("900");
        triaged(c, Category.OTHER, Severity.MEDIUM);
        c.compliance(new ComplianceAssessment(Verdict.BLOCK, List.of("POL-SAN-01"), "r"));
        c.resolution(new Resolution(ResolutionAction.REPAIR_AND_RESUBMIT, List.of(), "m", 0.9));
        assertEquals(ResolutionAction.ESCALATE_COMPLIANCE, guard.reconcile(c).orElseThrow().resolution().action());
    }

    @Test
    void autoExecutesSmallLowRiskResolution() {
        PaymentCase c = caseOf("500");
        triaged(c, Category.DUPLICATE_PAYMENT, Severity.LOW);
        c.resolution(new Resolution(ResolutionAction.CANCEL_DUPLICATE, List.of("cancel"), "m", 0.95));
        assertTrue(guard.humanReason(c).isEmpty());
    }

    @Test
    void fourEyesAppliesAtThreshold() {
        PaymentCase c = caseOf("10000");
        triaged(c, Category.CURRENCY_MISMATCH, Severity.MEDIUM);
        c.resolution(new Resolution(ResolutionAction.REPAIR_AND_RESUBMIT, List.of(), "m", 0.95));
        assertTrue(guard.humanReason(c).orElseThrow().contains("Four-eyes"));
    }

    @Test
    void sensitiveActionsAlwaysNeedApprover() {
        for (ResolutionAction a : List.of(ResolutionAction.ESCALATE_COMPLIANCE, ResolutionAction.REQUEST_LIMIT_OVERRIDE,
                ResolutionAction.RETURN_TO_ORIGINATOR)) {
            PaymentCase c = caseOf("10");
            triaged(c, Category.OTHER, Severity.LOW);
            c.resolution(new Resolution(a, List.of(), "m", 0.99));
            assertTrue(guard.humanReason(c).isPresent(), a.name());
        }
    }

    @Test
    void lowConfidenceAndLowJudgeScoreGoToHuman() {
        PaymentCase c = caseOf("100");
        triaged(c, Category.DUPLICATE_PAYMENT, Severity.LOW);
        c.resolution(new Resolution(ResolutionAction.CANCEL_DUPLICATE, List.of(), "m", 0.40));
        assertTrue(guard.humanReason(c).orElseThrow().contains("confidence"));

        PaymentCase d = caseOf("100");
        triaged(d, Category.DUPLICATE_PAYMENT, Severity.LOW);
        d.resolution(new Resolution(ResolutionAction.CANCEL_DUPLICATE, List.of(), "m", 0.95));
        d.judge(new com.eveningcodes.payops.domain.JudgeScore(2, "inconsistent"));
        assertTrue(guard.humanReason(d).orElseThrow().contains("Judge"));
    }

    @Test
    void injectionAlwaysGoesToHumanAndRequiresCompliance() {
        PaymentCase c = caseOf("100");
        triaged(c, Category.DUPLICATE_PAYMENT, Severity.LOW);
        c.injectionFlagged(true);
        c.resolution(new Resolution(ResolutionAction.CANCEL_DUPLICATE, List.of(), "m", 0.99));
        assertTrue(guard.complianceRequired(c));
        assertFalse(guard.humanReason(c).isEmpty());
    }
}
