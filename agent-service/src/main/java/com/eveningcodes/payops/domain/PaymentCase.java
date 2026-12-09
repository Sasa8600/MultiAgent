package com.eveningcodes.payops.domain;

import com.eveningcodes.payops.common.Payment;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Mutable case aggregate. All mutation goes through synchronized methods; readers take a {@link #view()} snapshot. */
public class PaymentCase {

    private final String id;
    private final Payment payment;
    private final boolean evaluation;
    private final Instant createdAt = Instant.now();
    private final List<Step> steps = new ArrayList<>();

    private Instant updatedAt = createdAt;
    private CaseStatus status = CaseStatus.NEW;
    private TriageResult triage;
    private InvestigationReport investigation;
    private ComplianceAssessment compliance;
    private Resolution resolution;
    private JudgeScore judge;
    private String approvalReason;
    private String approver;
    private String outcomeNote;
    private boolean injectionFlagged;

    public PaymentCase(String id, Payment payment, boolean evaluation) {
        this.id = id;
        this.payment = payment;
        this.evaluation = evaluation;
    }

    public String id() {
        return id;
    }

    public Payment payment() {
        return payment;
    }

    public boolean evaluation() {
        return evaluation;
    }

    public synchronized CaseStatus status() {
        return status;
    }

    public synchronized void status(CaseStatus s) {
        this.status = s;
        touch();
    }

    public synchronized Step addStep(String agent, String kind, String summary, String detail, long latencyMs, String stepStatus) {
        Step s = new Step(steps.size() + 1, agent, kind, summary, detail, latencyMs, stepStatus, Instant.now().toString());
        steps.add(s);
        touch();
        return s;
    }

    public synchronized TriageResult triage() {
        return triage;
    }

    public synchronized void triage(TriageResult v) {
        this.triage = v;
        touch();
    }

    public synchronized InvestigationReport investigation() {
        return investigation;
    }

    public synchronized void investigation(InvestigationReport v) {
        this.investigation = v;
        touch();
    }

    public synchronized ComplianceAssessment compliance() {
        return compliance;
    }

    public synchronized void compliance(ComplianceAssessment v) {
        this.compliance = v;
        touch();
    }

    public synchronized Resolution resolution() {
        return resolution;
    }

    public synchronized void resolution(Resolution v) {
        this.resolution = v;
        touch();
    }

    public synchronized JudgeScore judge() {
        return judge;
    }

    public synchronized void judge(JudgeScore v) {
        this.judge = v;
        touch();
    }

    public synchronized void awaitApproval(String reason) {
        this.approvalReason = reason;
        this.status = CaseStatus.AWAITING_APPROVAL;
        touch();
    }

    public synchronized void decided(CaseStatus finalStatus, String by, String note) {
        this.status = finalStatus;
        this.approver = by;
        this.outcomeNote = note;
        touch();
    }

    public synchronized void injectionFlagged(boolean v) {
        this.injectionFlagged = v;
        touch();
    }

    public synchronized boolean injectionFlagged() {
        return injectionFlagged;
    }

    public synchronized boolean has(NextStep step) {
        return switch (step) {
            case TRIAGE -> triage != null;
            case INVESTIGATE -> investigation != null;
            case COMPLIANCE -> compliance != null;
            case RESOLVE -> resolution != null;
            default -> false;
        };
    }

    public synchronized CaseView view() {
        return new CaseView(id, payment, status, createdAt.toString(), updatedAt.toString(), List.copyOf(steps),
                triage, investigation, compliance, resolution, judge, approvalReason, approver, outcomeNote,
                injectionFlagged, evaluation);
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }
}
