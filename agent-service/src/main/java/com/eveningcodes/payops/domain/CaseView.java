package com.eveningcodes.payops.domain;

import com.eveningcodes.payops.common.Payment;
import java.util.List;

/** Immutable snapshot of a case: what the REST API and SSE stream send to the UI. */
public record CaseView(
        String id,
        Payment payment,
        CaseStatus status,
        String createdAt,
        String updatedAt,
        List<Step> steps,
        TriageResult triage,
        InvestigationReport investigation,
        ComplianceAssessment compliance,
        Resolution resolution,
        JudgeScore judge,
        String approvalReason,
        String approver,
        String outcomeNote,
        boolean injectionFlagged,
        boolean evaluation) {}
