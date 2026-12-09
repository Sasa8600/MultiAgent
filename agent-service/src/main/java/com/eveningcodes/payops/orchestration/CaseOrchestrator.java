package com.eveningcodes.payops.orchestration;

import com.eveningcodes.payops.agents.CaseFacts;
import com.eveningcodes.payops.agents.ComplianceAgent;
import com.eveningcodes.payops.agents.InvestigatorAgent;
import com.eveningcodes.payops.agents.JudgeAgent;
import com.eveningcodes.payops.agents.ResolverAgent;
import com.eveningcodes.payops.agents.SupervisorAgent;
import com.eveningcodes.payops.agents.TriageAgent;
import com.eveningcodes.payops.config.AppProperties;
import com.eveningcodes.payops.domain.CaseStatus;
import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.ComplianceAssessment;
import com.eveningcodes.payops.domain.Decision;
import com.eveningcodes.payops.domain.InvestigationReport;
import com.eveningcodes.payops.domain.JudgeScore;
import com.eveningcodes.payops.domain.NextStep;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.domain.Resolution;
import com.eveningcodes.payops.domain.TriageResult;
import com.eveningcodes.payops.guard.InjectionGuard;
import com.eveningcodes.payops.guard.PiiMasker;
import com.eveningcodes.payops.guard.PolicyGuard;
import com.eveningcodes.payops.rag.PolicyRetriever;
import com.eveningcodes.payops.stats.StatsService;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Orchestrator-workers pipeline:
 * <pre>
 *   guardrails -> loop { Supervisor proposes next step -> PolicyGuard validates -> worker runs }
 *              -> Resolver + Judge (evaluator-optimizer, one retry) -> PolicyGuard reconcile -> auto-execute | human approval
 * </pre>
 * The LLM agents propose; deterministic guards (PolicyGuard, InjectionGuard, PiiMasker) constrain.
 */
@Component
public class CaseOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(CaseOrchestrator.class);

    private final TriageAgent triage;
    private final InvestigatorAgent investigator;
    private final ComplianceAgent compliance;
    private final ResolverAgent resolver;
    private final SupervisorAgent supervisor;
    private final JudgeAgent judge;
    private final PolicyRetriever retriever;
    private final EventBus bus;
    private final StatsService stats;
    private final MeterRegistry meters;
    private final AppProperties props;
    private final PolicyGuard guard;

    public CaseOrchestrator(TriageAgent triage, InvestigatorAgent investigator, ComplianceAgent compliance,
                            ResolverAgent resolver, SupervisorAgent supervisor, JudgeAgent judge,
                            PolicyRetriever retriever, EventBus bus, StatsService stats, MeterRegistry meters,
                            AppProperties props) {
        this.triage = triage;
        this.investigator = investigator;
        this.compliance = compliance;
        this.resolver = resolver;
        this.supervisor = supervisor;
        this.judge = judge;
        this.retriever = retriever;
        this.bus = bus;
        this.stats = stats;
        this.meters = meters;
        this.props = props;
        var g = props.guardrails();
        this.guard = new PolicyGuard(g.fourEyesThreshold(), g.minConfidence(), g.minJudgeScore());
    }

    /** Runs the whole pipeline for one case. Never throws: failures turn into a human-approval task. */
    public void run(PaymentCase c) {
        try {
            doRun(c);
        } catch (RuntimeException e) {
            log.warn("Case {} needs a human: {}", c.id(), e.getMessage());
            c.addStep("Orchestrator", "SYSTEM", "Automation stopped: " + e.getMessage(), null, 0, "FAILED");
            c.awaitApproval("Automation failed (" + e.getMessage() + "); manual handling required");
            publish(c);
        }
        meters.counter("payops.case.outcome", "status", c.status().name()).increment();
    }

    private void doRun(PaymentCase c) {
        c.status(CaseStatus.IN_PROGRESS);
        publish(c);

        // 1) Deterministic guardrails before any LLM sees the case.
        var scan = InjectionGuard.scan(c.payment().freeText());
        c.injectionFlagged(scan.flagged());
        c.addStep("InjectionGuard", "GUARDRAIL",
                scan.flagged() ? "Prompt-injection pattern detected in free text: treated as data, human review required"
                        : "Free text scanned: no injection patterns",
                scan.flagged() ? String.join(" | ", scan.hits()) : null, 0, scan.flagged() ? "OVERRIDE" : "OK");
        String masked = PiiMasker.mask(c.payment().freeText());
        if (!masked.equals(c.payment().freeText())) {
            c.addStep("PiiMasker", "GUARDRAIL", "Masked personal data in free text before LLM calls", masked, 0, "OK");
        }
        publish(c);

        // 2) Supervisor-driven loop.
        int max = props.orchestration().maxSteps();
        for (int used = 1; used <= max; used++) {
            final int n = used;
            String state = StateRenderer.forSupervisor(c, n, max);
            Decision proposed = timed(c, "Supervisor", state, () -> supervisor.decide(state),
                    d -> d == null ? "no decision" : d.next() + ": " + d.reason());
            PolicyGuard.Checked checked = guard.validateDecision(proposed, c);
            if (checked.overrideNote() != null) {
                c.addStep("PolicyGuard", "GUARDRAIL", checked.overrideNote(), null, 0, "OVERRIDE");
                publish(c);
            }
            Decision d = checked.decision();
            switch (d.next()) {
                case TRIAGE -> runTriage(c);
                case INVESTIGATE -> runInvestigate(c);
                case COMPLIANCE -> runCompliance(c);
                case RESOLVE -> runResolve(c);
                case ESCALATE_HUMAN -> {
                    c.awaitApproval("Supervisor escalated: " + d.reason());
                    publish(c);
                    return;
                }
                case FINISH -> {
                    finish(c);
                    return;
                }
            }
        }
        c.awaitApproval("Step budget (" + max + ") exhausted before the workflow finished");
        publish(c);
    }

    private void runTriage(PaymentCase c) {
        String input = CaseFacts.render(c);
        TriageResult t = timed(c, "Triage", input, () -> triage.run(input),
                r -> r.category() + " / " + r.severity() + " (conf " + fmt(r.confidence()) + ")");
        c.triage(new TriageResult(t.category() == null ? Category.OTHER : t.category(), t.severity(), t.summary(), t.confidence()));
        publish(c);
    }

    private void runInvestigate(PaymentCase c) {
        String input = CaseFacts.render(c) + "\n" + StateRenderer.triage(c);
        InvestigationReport r = timed(c, "Investigator", input, () -> investigator.run(input),
                x -> "sanctionsHit=" + x.sanctionsHit() + ", accountValid=" + x.accountValid() + ", limitExceeded=" + x.limitExceeded()
                        + ", duplicate=" + (x.hasDuplicate() ? x.duplicateOf() : "none") + " | tools: " + String.join(", ", x.toolsUsed()));
        c.investigation(r);
        publish(c);
    }

    private void runCompliance(PaymentCase c) {
        String caseText = CaseFacts.render(c);
        String invText = StateRenderer.triage(c) + "\n" + StateRenderer.investigation(c);
        String query = (c.triage() == null ? "" : c.triage().category() + " ") + c.payment().errorText() + " "
                + (c.investigation() == null ? "" : c.investigation().rootCause());

        long t0 = System.nanoTime();
        PolicyRetriever.Retrieval rag = retriever.retrieve(query, 4);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        c.addStep("PolicyRetriever", "AGENT", "RAG: " + rag.chunks() + " policy extracts retrieved (" + String.join(", ", rag.ruleIds()) + ")",
                rag.context(), ms, "OK");
        publish(c);

        ComplianceAssessment a = timed(c, "Compliance", caseText + invText + rag.context(),
                () -> compliance.run(caseText, invText, rag.context()),
                x -> x.verdict() + " (cites " + String.join(", ", x.citedRules()) + ")");
        c.compliance(a);
        publish(c);
    }

    private void runResolve(PaymentCase c) {
        String ctx = CaseFacts.render(c) + "\n" + StateRenderer.triage(c) + "\n" + StateRenderer.investigation(c) + "\n" + StateRenderer.compliance(c);
        Resolution r = timed(c, "Resolver", ctx, () -> resolver.run(ctx, null),
                x -> x.action() + " (conf " + fmt(x.confidence()) + ")");
        c.resolution(r);
        JudgeScore j = judgeIt(c);

        if (j.score() < props.guardrails().minJudgeScore()) {
            // Evaluator-optimizer: one retry with the judge's feedback.
            c.addStep("Orchestrator", "SYSTEM", "Judge scored " + j.score() + "/5; asking the Resolver to revise", j.feedback(), 0, "OK");
            publish(c);
            String ctx2 = ctx + "\n" + StateRenderer.resolution(c);
            Resolution r2 = timed(c, "Resolver", ctx2, () -> resolver.run(ctx2, j.feedback()),
                    x -> "Revised: " + x.action() + " (conf " + fmt(x.confidence()) + ")");
            c.resolution(r2);
            judgeIt(c);
        }
        publish(c);
    }

    private JudgeScore judgeIt(PaymentCase c) {
        String ctx = CaseFacts.render(c) + "\n" + StateRenderer.triage(c) + "\n" + StateRenderer.investigation(c) + "\n"
                + StateRenderer.compliance(c) + "\n" + StateRenderer.resolution(c);
        JudgeScore j = timed(c, "Judge", ctx, () -> judge.judge(ctx), x -> "Score " + x.score() + "/5: " + x.feedback());
        c.judge(j);
        return j;
    }

    private void finish(PaymentCase c) {
        Optional<PolicyGuard.Reconciled> rec = guard.reconcile(c);
        rec.ifPresent(r -> {
            c.resolution(r.resolution());
            c.addStep("PolicyGuard", "GUARDRAIL", r.note(), null, 0, "OVERRIDE");
        });
        Optional<String> human = guard.humanReason(c);
        if (human.isPresent()) {
            c.addStep("PolicyGuard", "GUARDRAIL", "Human approval required: " + human.get(), null, 0, "OK");
            c.awaitApproval(human.get());
        } else {
            String note = ActionExecutor.execute(c);
            c.addStep("ActionExecutor", "SYSTEM", "Auto-executed: " + note, null, 0, "OK");
            c.decided(CaseStatus.RESOLVED, "auto", note);
        }
        publish(c);
    }

    /** Human decision from the dashboard. */
    public PaymentCase approve(PaymentCase c, String approver, String comment) {
        requireAwaiting(c);
        String note = c.resolution() == null ? "Handled manually" : ActionExecutor.execute(c);
        c.addStep(approver, "HUMAN", "Approved" + (comment == null || comment.isBlank() ? "" : ": " + comment), note, 0, "OK");
        c.decided(CaseStatus.RESOLVED, approver, note);
        meters.counter("payops.case.outcome", "status", "APPROVED").increment();
        publish(c);
        return c;
    }

    public PaymentCase reject(PaymentCase c, String approver, String comment) {
        requireAwaiting(c);
        c.addStep(approver, "HUMAN", "Rejected" + (comment == null || comment.isBlank() ? "" : ": " + comment), null, 0, "OK");
        c.decided(CaseStatus.REJECTED, approver, "Rejected by " + approver);
        meters.counter("payops.case.outcome", "status", "REJECTED").increment();
        publish(c);
        return c;
    }

    private static void requireAwaiting(PaymentCase c) {
        if (c.status() != CaseStatus.AWAITING_APPROVAL) {
            throw new IllegalStateException("Case " + c.id() + " is " + c.status() + ", not AWAITING_APPROVAL");
        }
    }

    private <T> T timed(PaymentCase c, String agent, String input, Supplier<T> call, Function<T, String> summary) {
        long t0 = System.nanoTime();
        try {
            T out = call.get();
            long ms = (System.nanoTime() - t0) / 1_000_000;
            String s = summary.apply(out);
            c.addStep(agent, "AGENT", s, String.valueOf(out), ms, "OK");
            stats.record(agent, ms, input.length(), String.valueOf(out).length(), true);
            meters.timer("payops.agent.duration", "agent", agent).record(ms, TimeUnit.MILLISECONDS);
            publish(c);
            return out;
        } catch (RuntimeException e) {
            long ms = (System.nanoTime() - t0) / 1_000_000;
            c.addStep(agent, "AGENT", "FAILED: " + e.getMessage(), null, ms, "FAILED");
            stats.record(agent, ms, input.length(), 0, false);
            meters.counter("payops.agent.failures", "agent", agent).increment();
            publish(c);
            throw new AgentFailure(agent, e);
        }
    }

    private void publish(PaymentCase c) {
        if (!c.evaluation()) {
            bus.publish("case", c.view());
        }
    }

    private static String fmt(double d) {
        return String.format(java.util.Locale.ROOT, "%.2f", d);
    }
}
