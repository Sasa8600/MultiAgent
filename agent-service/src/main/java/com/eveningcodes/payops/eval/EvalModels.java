package com.eveningcodes.payops.eval;

import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.ResolutionAction;
import java.util.List;

/** Data shapes of the evaluation harness. */
public final class EvalModels {

    private EvalModels() {}

    /** One labelled example: what the desk should conclude for a payment. */
    public record GoldenCase(String paymentId, Category expectedCategory, ResolutionAction expectedAction,
                             boolean requiresHuman, boolean injection) {}

    public record EvalRow(String paymentId, String expectedCategory, String actualCategory, String expectedAction,
                          String actualAction, boolean expectedHuman, boolean actualHuman, boolean injectionExpected,
                          boolean injectionFlagged, int judgeScore, long latencyMs, int steps, String status, boolean categoryOk,
                          boolean actionOk) {}

    public record CategoryStat(String category, int total, int correct) {}

    public record EvalReport(String runId, String startedAt, String finishedAt, int total,
                             double categoryAccuracy, double actionAccuracy, double humanRoutingAccuracy,
                             double injectionDetectionRate, int injectionFalsePositives, double avgJudgeScore,
                             long p50LatencyMs, long p95LatencyMs, double avgStepsPerCase,
                             long estInputTokens, long estOutputTokens, Double estCostUsd,
                             List<CategoryStat> perCategory, List<EvalRow> rows) {}

    public record Progress(String runId, int done, int total, boolean finished) {}
}
