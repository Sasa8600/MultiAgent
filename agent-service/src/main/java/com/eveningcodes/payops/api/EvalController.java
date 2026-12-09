package com.eveningcodes.payops.api;

import com.eveningcodes.payops.eval.EvalModels.EvalReport;
import com.eveningcodes.payops.eval.EvaluationService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final EvaluationService eval;

    public EvalController(EvaluationService eval) {
        this.eval = eval;
    }

    @PostMapping("/run")
    public ResponseEntity<Object> run() {
        try {
            return ResponseEntity.accepted().body(Map.of("runId", eval.start()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/latest")
    public ResponseEntity<EvalReport> latest() {
        EvalReport r = eval.latest();
        return r == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(r);
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("running", eval.running(), "hasReport", eval.latest() != null);
    }
}
