package com.eveningcodes.payops.api;

import com.eveningcodes.payops.api.Dtos.ApprovalRequest;
import com.eveningcodes.payops.domain.CaseView;
import com.eveningcodes.payops.domain.PaymentCase;
import com.eveningcodes.payops.ingest.ExceptionSimulator;
import com.eveningcodes.payops.orchestration.CaseOrchestrator;
import com.eveningcodes.payops.orchestration.CaseStore;
import com.eveningcodes.payops.orchestration.EventBus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
public class CaseController {

    private final CaseStore store;
    private final CaseOrchestrator orchestrator;
    private final ExceptionSimulator simulator;
    private final EventBus bus;

    public CaseController(CaseStore store, CaseOrchestrator orchestrator, ExceptionSimulator simulator, EventBus bus) {
        this.store = store;
        this.orchestrator = orchestrator;
        this.simulator = simulator;
        this.bus = bus;
    }

    @GetMapping("/cases")
    public List<CaseView> list() {
        return store.list();
    }

    @GetMapping("/cases/{id}")
    public ResponseEntity<Object> get(@PathVariable String id) {
        Optional<PaymentCase> c = store.find(id);
        if (c.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Unknown case " + id));
        }
        return ResponseEntity.ok(c.get().view());
    }

    /** Pushes N synthetic payment exceptions into the pipeline (directly, or via Kafka when payops.kafka.enabled=true). */
    @PostMapping("/cases/simulate")
    public Map<String, Object> simulate(@RequestParam(defaultValue = "3") int count) {
        int n = Math.max(1, Math.min(10, count));
        return Map.of("submitted", simulator.simulate(n));
    }

    @PostMapping("/cases/{id}/approve")
    public ResponseEntity<Object> approve(@PathVariable String id, @RequestBody ApprovalRequest body) {
        return decide(id, body, true);
    }

    @PostMapping("/cases/{id}/reject")
    public ResponseEntity<Object> reject(@PathVariable String id, @RequestBody ApprovalRequest body) {
        return decide(id, body, false);
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return bus.subscribe();
    }

    private ResponseEntity<Object> decide(String id, ApprovalRequest body, boolean approve) {
        Optional<PaymentCase> c = store.find(id);
        if (c.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Unknown case " + id));
        }
        String who = body == null || body.approver() == null || body.approver().isBlank() ? "" : body.approver().trim();
        if (who.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "approver is required"));
        }
        try {
            PaymentCase done = approve
                    ? orchestrator.approve(c.get(), who, body.comment())
                    : orchestrator.reject(c.get(), who, body.comment());
            return ResponseEntity.ok(done.view());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }
}
