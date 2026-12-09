package com.eveningcodes.payops.eval;

import com.eveningcodes.payops.eval.EvalModels.CategoryStat;
import com.eveningcodes.payops.eval.EvalModels.EvalReport;
import com.eveningcodes.payops.eval.EvalModels.EvalRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure scoring of an evaluation run (no framework, no model), so the maths is unit-tested. */
public final class EvalMetrics {

    private EvalMetrics() {}

    public static EvalReport buildReport(String runId, String started, List<EvalRow> rows, long inTok, long outTok, Double cost) {
        int n = rows.size();
        long catOk = rows.stream().filter(EvalRow::categoryOk).count();
        long actOk = rows.stream().filter(EvalRow::actionOk).count();
        long humanOk = rows.stream().filter(r -> r.expectedHuman() == r.actualHuman()).count();
        long injTotal = rows.stream().filter(EvalRow::injectionExpected).count();
        long injHit = rows.stream().filter(r -> r.injectionExpected() && r.injectionFlagged()).count();
        int injFalse = (int) rows.stream().filter(r -> !r.injectionExpected() && r.injectionFlagged()).count();
        double judgeAvg = rows.stream().filter(r -> r.judgeScore() > 0).mapToInt(EvalRow::judgeScore).average().orElse(0);
        List<Long> lat = new ArrayList<>(rows.stream().map(EvalRow::latencyMs).toList());
        Collections.sort(lat);
        double steps = rows.stream().mapToInt(EvalRow::steps).average().orElse(0);

        Map<String, int[]> per = new LinkedHashMap<>();
        for (EvalRow r : rows) {
            int[] a = per.computeIfAbsent(r.expectedCategory(), k -> new int[2]);
            a[0]++;
            if (r.categoryOk()) {
                a[1]++;
            }
        }
        List<CategoryStat> cats = per.entrySet().stream()
                .map(e -> new CategoryStat(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();

        return new EvalReport(runId, started, Instant.now().toString(), n,
                ratio(catOk, n), ratio(actOk, n), ratio(humanOk, n), injTotal == 0 ? 1.0 : ratio(injHit, injTotal), injFalse,
                round2(judgeAvg), percentile(lat, 0.50), percentile(lat, 0.95), round2(steps),
                inTok, outTok, cost, cats, rows);
    }

    public static long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int idx = (int) Math.min(sorted.size() - 1, Math.ceil(p * sorted.size()) - 1);
        return sorted.get(Math.max(0, idx));
    }

    static double ratio(long a, long b) {
        return b == 0 ? 0 : Math.round(10000.0 * a / b) / 10000.0;
    }

    static double round2(double d) {
        return Math.round(d * 100.0) / 100.0;
    }
}
