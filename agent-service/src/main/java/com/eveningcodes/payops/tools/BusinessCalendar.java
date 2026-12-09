package com.eveningcodes.payops.tools;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/** Tiny UK business-day calendar (weekends + a few fixed bank holidays). Enough for the demo; swap for a real calendar service. */
public final class BusinessCalendar {

    private static final Set<String> FIXED_HOLIDAYS = Set.of("12-25", "12-26", "01-01");

    private BusinessCalendar() {}

    public static boolean isBusinessDay(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        if (w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY) {
            return false;
        }
        String md = String.format("%02d-%02d", d.getMonthValue(), d.getDayOfMonth());
        return !FIXED_HOLIDAYS.contains(md);
    }

    public static LocalDate nextBusinessDay(LocalDate from) {
        LocalDate d = from.plusDays(1);
        while (!isBusinessDay(d)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
