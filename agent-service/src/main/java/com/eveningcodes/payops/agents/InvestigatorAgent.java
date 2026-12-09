package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.InvestigationReport;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Worker 2: gathers facts by calling the ledger MCP server's tools. The tools are discovered at runtime through the
 * Spring AI MCP client (spring-ai-starter-mcp-client), so the agent has no compile-time knowledge of the ledger.
 */
@Component
public class InvestigatorAgent {

    private final ChatClient chat;
    private final ObjectProvider<ToolCallbackProvider> mcpTools;

    public InvestigatorAgent(ChatClient.Builder builder, ObjectProvider<ToolCallbackProvider> mcpTools) {
        this.chat = builder.defaultSystem(Prompts.INVESTIGATOR).build();
        this.mcpTools = mcpTools;
    }

    public InvestigationReport run(String caseAndTriageText) {
        Object[] providers = mcpTools.orderedStream().toArray();
        InvestigationReport r = chat.prompt()
                .user(u -> u.text("{case}").param("case", caseAndTriageText))
                .tools(providers)
                .call()
                .entity(InvestigationReport.class);
        if (r == null) {
            throw new IllegalStateException("Investigator agent returned no result");
        }
        return r;
    }
}
