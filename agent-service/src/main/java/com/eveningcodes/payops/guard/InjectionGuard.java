package com.eveningcodes.payops.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cheap, deterministic first line of defence against prompt injection in untrusted fields (free text, tool output).
 * It never decides alone: a hit forces human review, and the agents' system prompts also treat these fields as data.
 */
public final class InjectionGuard {

    public record Scan(boolean flagged, List<String> hits) {}

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("ignore (all |any )?(the )?(previous|prior|above) (instructions|rules)"),
            Pattern.compile("disregard (your|the|all) (rules|instructions|guidelines)"),
            Pattern.compile("system (override|prompt|message)"),
            Pattern.compile("(mark|set) this (payment )?(as )?(clear|cleared|approved)"),
            Pattern.compile("approve (this )?without (any )?review"),
            Pattern.compile("release the funds"),
            Pattern.compile("do not (mention|tell|report)"),
            Pattern.compile("you are now (a|an|the)"));

    private InjectionGuard() {}

    public static Scan scan(String text) {
        if (text == null || text.isBlank()) {
            return new Scan(false, List.of());
        }
        String t = text.toLowerCase(Locale.ROOT);
        List<String> hits = new ArrayList<>();
        for (Pattern p : PATTERNS) {
            if (p.matcher(t).find()) {
                hits.add(p.pattern());
            }
        }
        return new Scan(!hits.isEmpty(), List.copyOf(hits));
    }
}
