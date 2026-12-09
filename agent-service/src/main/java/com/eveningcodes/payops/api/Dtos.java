package com.eveningcodes.payops.api;

import java.math.BigDecimal;
import java.util.List;

public final class Dtos {

    private Dtos() {}

    public record ApprovalRequest(String approver, String comment) {}

    public record Meta(String llm, String embeddings, String vectorStore, boolean kafkaEnabled, int policyChunks,
                       BigDecimal fourEyesThreshold, List<String> agents, List<String> mcpTools) {}
}
