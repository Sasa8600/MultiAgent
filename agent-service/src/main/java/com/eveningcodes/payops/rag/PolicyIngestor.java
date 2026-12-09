package com.eveningcodes.payops.rag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** Chunks the policy markdown files and loads them into the VectorStore (idempotent: chunk ids are deterministic). */
@Component
public class PolicyIngestor implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PolicyIngestor.class);

    private final VectorStore vectorStore;
    private volatile boolean loaded;
    private volatile int chunkCount;

    public PolicyIngestor(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            ensureLoaded();
        } catch (RuntimeException e) {
            // Do not crash the app if the embedding endpoint is not up yet; the retriever retries on first use.
            log.warn("Policy ingestion deferred (embedding endpoint not reachable?): {}", e.getMessage());
        }
    }

    public synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        List<Document> docs = new ArrayList<>();
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath*:policies/*.md");
            for (Resource r : files) {
                String name = r.getFilename() == null ? "policy" : r.getFilename();
                String md = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                for (PolicyChunker.Chunk ch : PolicyChunker.chunk(name, md)) {
                    Map<String, Object> meta = new HashMap<>();
                    meta.put("source", ch.source());
                    meta.put("heading", ch.heading());
                    meta.put("ruleIds", String.join(",", ch.ruleIds()));
                    docs.add(Document.builder().id(ch.id()).text(ch.text()).metadata(meta).build());
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read policy files", e);
        }
        vectorStore.add(docs);
        chunkCount = docs.size();
        loaded = true;
        log.info("Loaded {} policy chunks into the vector store", chunkCount);
    }

    public int chunkCount() {
        return chunkCount;
    }
}
