package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.Resolution;
import com.eveningcodes.payops.tools.BusinessCalendarTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/** Worker 4: proposes the resolution. Uses an in-process @Tool (business calendar) alongside the MCP tools used elsewhere. */
@Component
public class ResolverAgent {

    private final ChatClient chat;
    private final BusinessCalendarTools calendarTools = new BusinessCalendarTools();

    public ResolverAgent(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(Prompts.RESOLVER).build();
    }

    /** @param judgeFeedback null on the first attempt; the Judge's feedback on the retry (evaluator-optimizer loop). */
    public Resolution run(String context, String judgeFeedback) {
        String fb = judgeFeedback == null || judgeFeedback.isBlank() ? "(none)" : judgeFeedback;
        Resolution r = chat.prompt()
                .user(u -> u.text("{ctx}\n\nJUDGE_FEEDBACK: {fb}").param("ctx", context).param("fb", fb))
                .tools(calendarTools)
                .call()
                .entity(Resolution.class);
        if (r == null) {
            throw new IllegalStateException("Resolver agent returned no result");
        }
        return r;
    }
}
