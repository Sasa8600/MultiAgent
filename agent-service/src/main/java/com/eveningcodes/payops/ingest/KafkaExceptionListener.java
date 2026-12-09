package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.orchestration.CaseIntake;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "payops.kafka", name = "enabled", havingValue = "true")
public class KafkaExceptionListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaExceptionListener.class);

    private final CaseIntake intake;

    public KafkaExceptionListener(CaseIntake intake) {
        this.intake = intake;
    }

    @KafkaListener(topics = "${payops.kafka.topic}", groupId = "payops-agents")
    public void onMessage(String value) {
        try {
            intake.submit(PaymentJson.fromJson(value));
        } catch (RuntimeException e) {
            // Poison message: log and skip. Production: route to a dead-letter topic.
            log.warn("Skipping malformed exception event: {}", e.getMessage());
        }
    }
}
