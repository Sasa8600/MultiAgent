package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.JudgeScore;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/** Independent LLM-as-judge used for the evaluator-optimizer loop and for the evaluation harness. */
@Component
public class JudgeAgent {

    private final ChatClient chat;

    public JudgeAgent(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(Prompts.JUDGE).build();
    }

    public JudgeScore judge(String fullContext) {
        JudgeScore s = chat.prompt()
                .user(u -> u.text("{ctx}").param("ctx", fullContext))
                .call()
                .entity(JudgeScore.class);
        if (s == null) {
            throw new IllegalStateException("Judge returned no result");
        }
        return s;
    }
}
