package com.eveningcodes.payops.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

class PolicyChunkerTest {

    @Test
    void oneChunkPerSectionWithRuleIds() {
        String md = "# Title\n\nintro\n\n## POL-AAA-01 First\nbody one\n\n## POL-AAA-02 Second\nbody two mentions POL-BBB-07\n";
        List<PolicyChunker.Chunk> chunks = PolicyChunker.chunk("x.md", md);
        assertEquals(2, chunks.size());
        assertEquals(List.of("POL-AAA-01"), chunks.get(0).ruleIds());
        assertEquals(List.of("POL-AAA-02", "POL-BBB-07"), chunks.get(1).ruleIds());
        assertTrue(chunks.get(0).text().startsWith("Title - POL-AAA-01 First"));
    }

    @Test
    void chunkIdsAreStableAcrossRuns() {
        String md = "# T\n## POL-AAA-01 A\nbody\n";
        assertEquals(PolicyChunker.chunk("a.md", md).get(0).id(), PolicyChunker.chunk("a.md", md).get(0).id());
    }

    @Test
    void realPolicyFilesAreWellFormed() throws Exception {
        File dir = new File("agent-service/src/main/resources/policies");
        if (!dir.isDirectory()) {
            dir = new File("src/main/resources/policies");
        }
        File[] files = dir.listFiles((d, n) -> n.endsWith(".md"));
        assertTrue(files != null && files.length >= 8, "expected the policy corpus");
        int total = 0;
        for (File f : files) {
            List<PolicyChunker.Chunk> cs = PolicyChunker.chunk(f.getName(), Files.readString(f.toPath()));
            assertTrue(!cs.isEmpty(), f.getName());
            for (PolicyChunker.Chunk c : cs) {
                assertTrue(!c.ruleIds().isEmpty(), f.getName() + " section without rule id: " + c.heading());
                total++;
            }
        }
        assertTrue(total >= 25);
    }
}
