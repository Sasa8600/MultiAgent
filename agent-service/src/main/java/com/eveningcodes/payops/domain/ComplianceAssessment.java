package com.eveningcodes.payops.domain;

import java.util.List;

/** Output of the Compliance agent: verdict grounded in retrieved policy extracts (RAG). */
public record ComplianceAssessment(Verdict verdict, List<String> citedRules, String rationale) {

    public ComplianceAssessment {
        citedRules = citedRules == null ? List.of() : List.copyOf(citedRules);
    }
}
