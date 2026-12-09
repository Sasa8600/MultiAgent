package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.Decision;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/** The orchestrator in an orchestrator-workers design: decides which worker runs next. PolicyGuard validates its choice. */
@Component
public class SupervisorAgent {

    private final ChatClient chat;

    public SupervisorAgent(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(Prompts.SUPERVISOR).build();
    }

    public Decision decide(String stateText) {
        return chat.prompt()
                .user(u -> u.text("{state}").param("state", stateText))
                .call()
                .entity(Decision.class);
    }
}
