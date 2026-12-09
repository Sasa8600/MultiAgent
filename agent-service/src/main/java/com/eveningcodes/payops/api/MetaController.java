package com.eveningcodes.payops.api;

import com.eveningcodes.payops.api.Dtos.Meta;
import com.eveningcodes.payops.config.AppProperties;
import com.eveningcodes.payops.orchestration.CaseStore;
import com.eveningcodes.payops.rag.PolicyIngestor;
import com.eveningcodes.payops.stats.StatsService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class MetaController {

    private final AppProperties props;
    private final PolicyIngestor ingestor;
    private final ObjectProvider<ToolCallbackProvider> mcpTools;
    private final StatsService stats;
    private final CaseStore store;

    public MetaController(AppProperties props, PolicyIngestor ingestor, ObjectProvider<ToolCallbackProvider> mcpTools,
                          StatsService stats, CaseStore store) {
        this.props = props;
        this.ingestor = ingestor;
        this.mcpTools = mcpTools;
        this.stats = stats;
        this.store = store;
    }

    @GetMapping("/meta")
    public Meta meta() {
        List<String> tools = new ArrayList<>();
        try {
            for (ToolCallbackProvider p : mcpTools.orderedStream().toList()) {
                for (ToolCallback cb : p.getToolCallbacks()) {
                    tools.add(cb.getToolDefinition().name());
                }
            }
        } catch (RuntimeException e) {
            tools.add("(MCP server not reachable: " + e.getMessage() + ")");
        }
        var d = props.display();
        return new Meta(d.llm(), d.embeddings(), d.vectorStore(), props.kafka().enabled(), ingestor.chunkCount(),
                props.guardrails().fourEyesThreshold(),
                List.of("Supervisor", "Triage", "Investigator", "Compliance", "Resolver", "Judge"), tools);
    }

    @GetMapping("/stats")
    public StatsService.Summary stats() {
        return stats.summary(store.size(), store.countsByStatus());
    }
}
