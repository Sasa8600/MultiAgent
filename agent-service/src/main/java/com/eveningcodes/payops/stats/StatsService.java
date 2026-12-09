package com.eveningcodes.payops.stats;

import com.eveningcodes.payops.config.AppProperties;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Component;

/**
 * In-memory run statistics for the dashboard (Micrometer/Prometheus metrics are recorded separately).
 * Token counts are ESTIMATES (characters / 4) because the demo works with any OpenAI-compatible endpoint.
 */
@Component
public class StatsService {

    public record AgentStat(String agent, long calls, long failures, double avgLatencyMs, long estInputTokens, long estOutputTokens) {}

    public record Summary(long casesTotal, Map<String, Long> byStatus, List<AgentStat> agents, long estInputTokens,
                          long estOutputTokens, Double estCostUsd) {}

    private static final class Agg {
        final LongAdder calls = new LongAdder();
        final LongAdder failures = new LongAdder();
        final LongAdder latencyMs = new LongAdder();
        final LongAdder inChars = new LongAdder();
        final LongAdder outChars = new LongAdder();
    }

    private final Map<String, Agg> byAgent = new ConcurrentHashMap<>();
    private final AppProperties props;

    public StatsService(AppProperties props) {
        this.props = props;
    }

    public void record(String agent, long latencyMs, int inChars, int outChars, boolean ok) {
        Agg a = byAgent.computeIfAbsent(agent, k -> new Agg());
        a.calls.increment();
        a.latencyMs.add(latencyMs);
        a.inChars.add(inChars);
        a.outChars.add(outChars);
        if (!ok) {
            a.failures.increment();
        }
    }

    public Summary summary(long casesTotal, Map<String, Long> byStatus) {
        List<AgentStat> list = new ArrayList<>();
        long in = 0;
        long out = 0;
        for (Map.Entry<String, Agg> e : byAgent.entrySet()) {
            Agg a = e.getValue();
            long calls = a.calls.sum();
            long inTok = a.inChars.sum() / 4;
            long outTok = a.outChars.sum() / 4;
            in += inTok;
            out += outTok;
            list.add(new AgentStat(e.getKey(), calls, a.failures.sum(), calls == 0 ? 0 : (double) a.latencyMs.sum() / calls, inTok, outTok));
        }
        list.sort(Comparator.comparing(AgentStat::agent));
        Double cost = null;
        var pr = props.pricing();
        if (pr != null && pr.inputPerMillion() != null && pr.outputPerMillion() != null) {
            cost = in / 1_000_000.0 * pr.inputPerMillion() + out / 1_000_000.0 * pr.outputPerMillion();
        }
        return new Summary(casesTotal, new TreeMap<>(byStatus), list, in, out, cost);
    }

    /** Estimated tokens so far as {input, output}. */
    public long[] estTokens() {
        long in = 0;
        long out = 0;
        for (Agg a : byAgent.values()) {
            in += a.inChars.sum();
            out += a.outChars.sum();
        }
        return new long[] {in / 4, out / 4};
    }

    public Double estCost(long inTokens, long outTokens) {
        var pr = props.pricing();
        if (pr == null || pr.inputPerMillion() == null || pr.outputPerMillion() == null) {
            return null;
        }
        return inTokens / 1_000_000.0 * pr.inputPerMillion() + outTokens / 1_000_000.0 * pr.outputPerMillion();
    }
}
