package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.TriageResult;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/** Worker 1: classifies the failed payment. Pure LLM reasoning, no tools; typed output via Spring AI structured output. */
@Component
public class TriageAgent {

    private final ChatClient chat;

    public TriageAgent(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(Prompts.TRIAGE).build();
    }

    public TriageResult run(String caseText) {
        TriageResult r = chat.prompt()
                .user(u -> u.text("{case}").param("case", caseText))
                .call()
                .entity(TriageResult.class);
        if (r == null) {
            throw new IllegalStateException("Triage agent returned no result");
        }
        return r;
    }
}
