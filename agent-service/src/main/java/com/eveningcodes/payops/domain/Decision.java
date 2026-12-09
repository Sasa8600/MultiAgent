package com.eveningcodes.payops.domain;

/** Output of the Supervisor agent: which worker runs next. */
public record Decision(NextStep next, String reason) {}
