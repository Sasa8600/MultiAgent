package com.eveningcodes.payops.domain;

/** Output of the Judge agent (LLM-as-judge): 1 (poor) to 5 (excellent). */
public record JudgeScore(int score, String feedback) {}
