package com.eveningcodes.payops.eval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.eveningcodes.payops.eval.EvalModels.EvalReport;
import com.eveningcodes.payops.eval.EvalModels.EvalRow;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvalMetricsTest {

    private static EvalRow row(String id, String expCat, String actCat, String expAct, String actAct, boolean expHuman,
                               boolean actHuman, boolean injExp, boolean injFlag, int judge, long ms) {
        return new EvalRow(id, expCat, actCat, expAct, actAct, expHuman, actHuman, injExp, injFlag, judge, ms, 6, "X",
                expCat.equals(actCat), expAct.equals(actAct));
    }

    @Test
    void computesAccuracyRoutingInjectionAndLatency() {
        List<EvalRow> rows = List.of(
                row("1", "A", "A", "X", "X", true, true, false, false, 5, 100),
                row("2", "A", "B", "X", "Y", false, true, false, false, 2, 300),
                row("3", "B", "B", "Y", "Y", false, false, true, true, 4, 200),
                row("4", "B", "B", "Y", "Y", true, true, true, false, 4, 400));
        EvalReport r = EvalMetrics.buildReport("run", "t0", rows, 1000, 500, null);
        assertEquals(4, r.total());
        assertEquals(0.75, r.categoryAccuracy(), 1e-9);
        assertEquals(0.75, r.actionAccuracy(), 1e-9);
        assertEquals(0.75, r.humanRoutingAccuracy(), 1e-9);
        assertEquals(0.5, r.injectionDetectionRate(), 1e-9);
        assertEquals(0, r.injectionFalsePositives());
        assertEquals(3.75, r.avgJudgeScore(), 1e-9);
        assertEquals(200, r.p50LatencyMs());
        assertEquals(400, r.p95LatencyMs());
        assertNull(r.estCostUsd());
        assertEquals(2, r.perCategory().size());
        assertEquals(1, r.perCategory().get(0).correct());
    }

    @Test
    void emptyRunDoesNotDivideByZero() {
        EvalReport r = EvalMetrics.buildReport("run", "t0", List.of(), 0, 0, null);
        assertEquals(0, r.total());
        assertEquals(0.0, r.categoryAccuracy(), 1e-9);
        assertEquals(1.0, r.injectionDetectionRate(), 1e-9);
    }
}
