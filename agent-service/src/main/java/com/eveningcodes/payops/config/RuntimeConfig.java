package com.eveningcodes.payops.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
public class RuntimeConfig {

    /** One virtual thread per case: agent calls are I/O-bound (LLM + MCP), so this scales cheaply. */
    @Bean(destroyMethod = "close")
    ExecutorService caseExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /** In-memory vector store for demo/dev. With -Ppgvector and Spring profile "pgvector", PgVectorStore replaces it. */
    @Bean
    @Profile("!pgvector")
    VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }
}
