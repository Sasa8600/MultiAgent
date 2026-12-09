package com.eveningcodes.payops.config;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Typed view of the {@code payops.*} settings in application.yml. */
@ConfigurationProperties(prefix = "payops")
public record AppProperties(
        Kafka kafka,
        Guardrails guardrails,
        Orchestration orchestration,
        Eval eval,
        Pricing pricing,
        Display display) {

    public record Kafka(boolean enabled, String topic) {}

    /** fourEyesThreshold: payments at/above this amount always need a human approver. */
    public record Guardrails(BigDecimal fourEyesThreshold, double minConfidence, int minJudgeScore) {}

    public record Orchestration(int maxSteps) {}

    public record Eval(int parallelism) {}

    /** USD per 1M tokens. Leave unset for local models: the UI then shows N/A rather than guessing. */
    public record Pricing(Double inputPerMillion, Double outputPerMillion) {}

    public record Display(String llm, String embeddings, String vectorStore) {}
}
