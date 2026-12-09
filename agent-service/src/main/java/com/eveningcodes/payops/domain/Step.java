package com.eveningcodes.payops.domain;

/**
 * One audit-trail entry. kind: AGENT | GUARDRAIL | HUMAN | SYSTEM. status: OK | FAILED | OVERRIDE.
 * Timestamps are ISO-8601 strings so the JSON shape does not depend on mapper configuration.
 */
public record Step(int seq, String agent, String kind, String summary, String detail, long latencyMs, String status, String at) {}
