package com.eveningcodes.payops.rag;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Splits a policy markdown file into one chunk per "## " section, keeping the document title and rule ids. */
public final class PolicyChunker {

    public record Chunk(String id, String source, String title, String heading, String text, List<String> ruleIds) {}

    private static final Pattern RULE_ID = Pattern.compile("POL-[A-Z]{2,5}-\\d{2}");

    private PolicyChunker() {}

    public static List<Chunk> chunk(String source, String markdown) {
        List<Chunk> out = new ArrayList<>();
        String title = source;
        String heading = null;
        StringBuilder body = new StringBuilder();
        int idx = 0;
        for (String line : markdown.split("\\R")) {
            if (line.startsWith("# ") && heading == null && out.isEmpty()) {
                title = line.substring(2).trim();
            } else if (line.startsWith("## ")) {
                if (heading != null) {
                    out.add(make(source, title, heading, body.toString(), idx++));
                }
                heading = line.substring(3).trim();
                body.setLength(0);
            } else if (heading != null) {
                body.append(line).append('\n');
            }
        }
        if (heading != null) {
            out.add(make(source, title, heading, body.toString(), idx));
        }
        return out;
    }

    private static Chunk make(String source, String title, String heading, String body, int idx) {
        String text = title + " - " + heading + "\n" + body.trim();
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        Matcher m = RULE_ID.matcher(heading + "\n" + body);
        while (m.find()) {
            ids.add(m.group());
        }
        String id = UUID.nameUUIDFromBytes((source + ":" + idx).getBytes(StandardCharsets.UTF_8)).toString();
        return new Chunk(id, source, title, heading, text, List.copyOf(ids));
    }
}
