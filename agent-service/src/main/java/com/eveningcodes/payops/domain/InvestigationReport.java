package com.eveningcodes.payops.domain;

import java.util.List;

/** Output of the Investigator agent: facts gathered through MCP tools (never guesses). */
public record InvestigationReport(
        String rootCause,
        boolean sanctionsHit,
        boolean accountValid,
        String accountStatus,
        boolean limitExceeded,
        String duplicateOf,
        List<String> evidence,
        List<String> toolsUsed,
        double confidence) {

    public InvestigationReport {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        toolsUsed = toolsUsed == null ? List.of() : List.copyOf(toolsUsed);
    }

    public boolean hasDuplicate() {
        return duplicateOf != null && !duplicateOf.isBlank() && !"none".equalsIgnoreCase(duplicateOf) && !"null".equalsIgnoreCase(duplicateOf);
    }
}
