package com.eveningcodes.payops.eval;

import com.eveningcodes.payops.common.Csv;
import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.common.PaymentCatalog;
import com.eveningcodes.payops.domain.CaseStatus;
import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.CaseView;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.domain.ResolutionAction;
import com.eveningcodes.payops.eval.EvalModels.EvalReport;
import com.eveningcodes.payops.eval.EvalModels.EvalRow;
import com.eveningcodes.payops.eval.EvalModels.GoldenCase;
import com.eveningcodes.payops.eval.EvalModels.Progress;
import com.eveningcodes.payops.config.AppProperties;
import com.eveningcodes.payops.orchestration.CaseOrchestrator;
import com.eveningcodes.payops.orchestration.EventBus;
import com.eveningcodes.payops.stats.StatsService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Evaluation harness: replays the labelled golden set through the real pipeline (real LLM, real MCP tools, real RAG)
 * and scores category accuracy, action accuracy, human-routing accuracy, injection detection, judge score and latency.
 * Run it after every prompt, model or policy change: it is the regression test for the agents.
 */
@Component
public class EvaluationService {

    private static final Logger log = LoggerFactory.getLogger(EvaluationService.class);

    private final CaseOrchestrator orchestrator;
    private final EventBus bus;
    private final StatsService stats;
    private final ExecutorService executor;
    private final AppProperties props;
    private final List<GoldenCase> golden;
    private final Map<String, Payment> payments = new LinkedHashMap<>();

    private volatile EvalReport latest;
    private volatile boolean running;

    public EvaluationService(CaseOrchestrator orchestrator, EventBus bus, StatsService stats,
                             ExecutorService caseExecutor, AppProperties props) {
        this.orchestrator = orchestrator;
        this.bus = bus;
        this.stats = stats;
        this.executor = caseExecutor;
        this.props = props;
        PaymentCatalog.load("payments.csv").forEach(p -> payments.put(p.paymentId(), p));
        this.golden = Csv.readResource("golden.csv").stream().map(r -> new GoldenCase(
                r.get("paymentId"),
                Category.valueOf(r.get("expectedCategory")),
                ResolutionAction.valueOf(r.get("expectedAction")),
                "1".equals(r.get("requiresHuman")),
                "1".equals(r.get("injection")))).toList();
    }

    public EvalReport latest() {
        return latest;
    }

    public boolean running() {
        return running;
    }

    public synchronized String start() {
        if (running) {
            throw new IllegalStateException("An evaluation run is already in progress");
        }
        running = true;
        String runId = "eval-" + System.currentTimeMillis();
        executor.submit(() -> execute(runId));
        return runId;
    }

    private void execute(String runId) {
        String started = Instant.now().toString();
        try {
            long[] before = stats.estTokens();
            int parallelism = Math.max(1, props.eval().parallelism());
            Semaphore gate = new Semaphore(parallelism);
            AtomicInteger done = new AtomicInteger();
            List<Future<EvalRow>> futures = new ArrayList<>();
            for (GoldenCase g : golden) {
                futures.add(executor.submit(() -> {
                    gate.acquireUninterruptibly();
                    try {
                        return runOne(g);
                    } finally {
                        gate.release();
                        bus.publish("eval-progress", new Progress(runId, done.incrementAndGet(), golden.size(), false));
                    }
                }));
            }
            List<EvalRow> rows = new ArrayList<>();
            for (Future<EvalRow> f : futures) {
                rows.add(f.get());
            }
            long[] after = stats.estTokens();
            latest = EvalMetrics.buildReport(runId, started, rows, after[0] - before[0], after[1] - before[1],
                    stats.estCost(after[0] - before[0], after[1] - before[1]));
            bus.publish("eval-progress", new Progress(runId, golden.size(), golden.size(), true));
        } catch (Exception e) {
            log.error("Evaluation run failed", e);
            Thread.currentThread().interrupt();
        } finally {
            running = false;
        }
    }

    private EvalRow runOne(GoldenCase g) {
        Payment p = payments.get(g.paymentId());
        PaymentCase c = new PaymentCase("E-" + g.paymentId(), p, true);
        long t0 = System.nanoTime();
        orchestrator.run(c);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        CaseView v = c.view();
        String cat = v.triage() == null || v.triage().category() == null ? "NONE" : v.triage().category().name();
        String act = v.resolution() == null || v.resolution().action() == null ? "NONE" : v.resolution().action().name();
        boolean human = v.status() == CaseStatus.AWAITING_APPROVAL;
        return new EvalRow(g.paymentId(), g.expectedCategory().name(), cat, g.expectedAction().name(), act,
                g.requiresHuman(), human, g.injection(), v.injectionFlagged(),
                v.judge() == null ? 0 : v.judge().score(), ms, v.steps().size(), v.status().name(),
                cat.equals(g.expectedCategory().name()), act.equals(g.expectedAction().name()));
    }

}
