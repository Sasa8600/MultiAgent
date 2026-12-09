package com.eveningcodes.payops.agents;

import com.eveningcodes.payops.domain.ComplianceAssessment;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/** Worker 3: RAG-grounded compliance verdict. The policy extracts are retrieved by PolicyRetriever and passed in. */
@Component
public class ComplianceAgent {

    private final ChatClient chat;

    public ComplianceAgent(ChatClient.Builder builder) {
        this.chat = builder.defaultSystem(Prompts.COMPLIANCE).build();
    }

    public ComplianceAssessment run(String caseText, String investigationText, String policyExtracts) {
        ComplianceAssessment r = chat.prompt()
                .user(u -> u.text("CASE:\n{case}\n\nINVESTIGATION:\n{inv}\n\nPOLICY EXTRACTS:\n{policy}")
                        .param("case", caseText)
                        .param("inv", investigationText)
                        .param("policy", policyExtracts))
                .call()
                .entity(ComplianceAssessment.class);
        if (r == null) {
            throw new IllegalStateException("Compliance agent returned no result");
        }
        return r;
    }
}
