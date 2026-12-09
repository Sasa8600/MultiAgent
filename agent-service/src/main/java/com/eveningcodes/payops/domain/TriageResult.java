package com.eveningcodes.payops.domain;

/** Output of the Triage agent. */
public record TriageResult(Category category, Severity severity, String summary, double confidence) {}
