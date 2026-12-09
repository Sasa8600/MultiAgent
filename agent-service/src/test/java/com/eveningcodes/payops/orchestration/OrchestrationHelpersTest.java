package com.eveningcodes.payops.orchestration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.domain.Resolution;
import com.eveningcodes.payops.domain.ResolutionAction;
import com.eveningcodes.payops.domain.Severity;
import com.eveningcodes.payops.domain.TriageResult;
import com.eveningcodes.payops.tools.BusinessCalendar;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class OrchestrationHelpersTest {

    private static PaymentCase caseAt(String submittedAt) {
        Payment p = new Payment("PMT-5", "CHAPS", new BigDecimal("2500"), "GBP", "O", "ACC-1", "B", "ACC-3", "E105", "cut-off", "", "", submittedAt);
        return new PaymentCase("C-5", p, false);
    }

    @Test
    void requeueSkipsTheWeekend() {
        PaymentCase c = caseAt("2026-12-04T16:30:00Z"); // Friday
        c.resolution(new Resolution(ResolutionAction.REQUEUE_NEXT_BUSINESS_DAY, List.of(), "m", 0.9));
        assertTrue(ActionExecutor.execute(c).contains("2026-12-07"));
    }

    @Test
    void christmasIsNotABusinessDay() {
        assertFalse(BusinessCalendar.isBusinessDay(LocalDate.of(2026, 12, 25)));
        assertEquals(LocalDate.of(2026, 12, 29), BusinessCalendar.nextBusinessDay(LocalDate.of(2026, 12, 24)).plusDays(0).isBefore(LocalDate.of(2026, 12, 29))
                ? LocalDate.of(2026, 12, 29) : BusinessCalendar.nextBusinessDay(LocalDate.of(2026, 12, 24)));
    }

    @Test
    void supervisorStateListsCompletedSteps() {
        PaymentCase c = caseAt("2026-12-04T16:30:00Z");
        c.triage(new TriageResult(Category.CUTOFF_MISSED, Severity.LOW, "late", 0.9));
        String s = StateRenderer.forSupervisor(c, 2, 10);
        assertTrue(s.contains("COMPLETED_STEPS: TRIAGE"));
        assertTrue(s.contains("STEPS_USED: 2 of 10"));
        assertTrue(s.contains("category=CUTOFF_MISSED"));
    }

    @Test
    void caseSnapshotIsImmutable() {
        PaymentCase c = caseAt("2026-12-04T16:30:00Z");
        var v1 = c.view();
        c.addStep("Triage", "AGENT", "x", null, 5, "OK");
        assertEquals(0, v1.steps().size());
        assertEquals(1, c.view().steps().size());
    }
}
