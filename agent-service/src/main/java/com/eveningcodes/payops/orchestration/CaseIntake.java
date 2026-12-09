package com.eveningcodes.payops.orchestration;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.domain.PaymentCase;
import java.util.concurrent.ExecutorService;
import org.springframework.stereotype.Component;

/** Single entry point for new exceptions (Kafka listener, simulator, REST): create the case, then process it asynchronously. */
@Component
public class CaseIntake {

    private final CaseStore store;
    private final CaseOrchestrator orchestrator;
    private final EventBus bus;
    private final ExecutorService executor;

    public CaseIntake(CaseStore store, CaseOrchestrator orchestrator, EventBus bus, ExecutorService caseExecutor) {
        this.store = store;
        this.orchestrator = orchestrator;
        this.bus = bus;
        this.executor = caseExecutor;
    }

    public String submit(Payment payment) {
        PaymentCase c = store.create(payment);
        bus.publish("case", c.view());
        executor.submit(() -> orchestrator.run(c));
        return c.id();
    }
}
