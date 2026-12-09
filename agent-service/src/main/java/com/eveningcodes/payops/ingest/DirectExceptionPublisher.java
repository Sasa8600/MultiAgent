package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.orchestration.CaseIntake;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "payops.kafka", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DirectExceptionPublisher implements ExceptionPublisher {

    private final CaseIntake intake;

    public DirectExceptionPublisher(CaseIntake intake) {
        this.intake = intake;
    }

    @Override
    public void publish(Payment payment) {
        intake.submit(payment);
    }
}
