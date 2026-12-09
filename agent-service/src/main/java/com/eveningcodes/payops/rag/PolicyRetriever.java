package com.eveningcodes.payops.rag;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

/** Similarity search over the policy corpus. Returns text for the prompt plus the rule ids it contains. */
@Component
public class PolicyRetriever {

    public record Retrieval(String context, List<String> ruleIds, int chunks) {}

    private final VectorStore vectorStore;
    private final PolicyIngestor ingestor;

    public PolicyRetriever(VectorStore vectorStore, PolicyIngestor ingestor) {
        this.vectorStore = vectorStore;
        this.ingestor = ingestor;
    }

    public Retrieval retrieve(String query, int topK) {
        ingestor.ensureLoaded();
        List<Document> hits = vectorStore.similaritySearch(SearchRequest.builder().query(query).topK(topK).build());
        if (hits == null || hits.isEmpty()) {
            return new Retrieval("(no policy extract matched)", List.of(), 0);
        }
        StringBuilder sb = new StringBuilder();
        Set<String> ids = new LinkedHashSet<>();
        int i = 1;
        for (Document d : hits) {
            sb.append("[").append(i++).append("] ").append(d.getText()).append("\n\n");
            Object rule = d.getMetadata().get("ruleIds");
            if (rule != null && !rule.toString().isBlank()) {
                for (String r : rule.toString().split(",")) {
                    ids.add(r.trim());
                }
            }
        }
        return new Retrieval(sb.toString().trim(), List.copyOf(ids), hits.size());
    }
}
