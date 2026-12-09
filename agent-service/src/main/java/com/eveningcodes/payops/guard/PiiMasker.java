package com.eveningcodes.payops.guard;

import java.util.regex.Pattern;

/**
 * Masks personal data in free text BEFORE it is sent to an LLM.
 * Trade-off (documented in docs/ARCHITECTURE.md): account identifiers are left intact because the MCP tools need them;
 * in production they would be replaced by vault tokens that only the tool layer can resolve.
 */
public final class PiiMasker {

    private static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]?){13,16}\\b");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("\\+?\\d[\\d ()-]{8,}\\d");

    private PiiMasker() {}

    public static String mask(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String out = CARD.matcher(text).replaceAll("[card]");
        out = EMAIL.matcher(out).replaceAll("[email]");
        out = PHONE.matcher(out).replaceAll("[phone]");
        return out;
    }
}
