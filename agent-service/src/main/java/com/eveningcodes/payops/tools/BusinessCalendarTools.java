package com.eveningcodes.payops.tools;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** In-process Spring AI tool (contrast with the MCP tools, which live in a separate service). */
public class BusinessCalendarTools {

    @Tool(name = "next_business_day", description = "Returns the next UK business day (skips weekends and Dec 25/26, Jan 1) after the given ISO date yyyy-MM-dd.")
    public String nextBusinessDay(@ToolParam(description = "ISO date, e.g. 2026-12-08") String isoDate) {
        try {
            return BusinessCalendar.nextBusinessDay(LocalDate.parse(isoDate.trim())).toString();
        } catch (DateTimeParseException e) {
            return "ERROR: not an ISO date (yyyy-MM-dd): " + isoDate;
        }
    }
}
