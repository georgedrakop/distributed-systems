package com.hua.mygov.govapp.core.service.features.admin.live;

import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals.CountedView;
import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals.TopVisitor;
import com.hua.mygov.govapp.core.service.features.admin.live.TrafficTotals.Traffic;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Τα σύνολα κίνησης, χωρίς Kafka και χωρίς Spring context.
 */
class TrafficTotalsTest {

    TrafficTotals totals = new TrafficTotals();

    @Test
    void empty_hasZerosAndNoLastView() {
        Traffic t = totals.snapshot();

        assertThat(t.visitors()).isZero();
        assertThat(t.views()).isZero();
        assertThat(t.lastViewAt()).isNull();
        assertThat(t.top()).isEmpty();
        assertThat(t.workers()).isEmpty();
    }

    @Test
    void keepsLatestTotalPerVisitor_andSumsViewsAndWorkers() {
        totals.update(view("alpha", "worker-1", 1, "2026-12-19T10:00:00Z"));
        totals.update(view("alpha", "worker-1", 2, "2026-12-19T10:00:05Z"));
        totals.update(view("beta", "worker-2", 5, "2026-12-19T10:00:03Z"));

        Traffic t = totals.snapshot();

        assertThat(t.visitors()).isEqualTo(2);
        assertThat(t.views()).isEqualTo(7);                       // 2 + 5, όχι 1 + 2 + 5
        assertThat(t.lastViewAt()).isEqualTo(Instant.parse("2026-12-19T10:00:05Z"));
        assertThat(t.top()).containsExactly(new TopVisitor("beta", 5), new TopVisitor("alpha", 2));
        assertThat(t.workers()).isEqualTo(Map.of("worker-1", 2L, "worker-2", 5L));
    }

    @Test
    void olderMessage_doesNotLowerTheCounter() {
        totals.update(view("alpha", "worker-1", 4, "2026-12-19T10:00:05Z"));
        totals.update(view("alpha", "worker-3", 3, "2026-12-19T10:00:01Z"));   // καθυστερημένο μήνυμα

        assertThat(totals.snapshot().top()).containsExactly(new TopVisitor("alpha", 4));
    }

    @Test
    void top_isLimitedToTen() {
        for (int i = 0; i < 15; i++) {
            totals.update(view("v" + i, "worker-1", i + 1, "2026-12-19T10:00:00Z"));
        }

        Traffic t = totals.snapshot();
        assertThat(t.visitors()).isEqualTo(15);
        assertThat(t.top()).hasSize(10);
        assertThat(t.top().getFirst()).isEqualTo(new TopVisitor("v14", 15));
    }

    private static CountedView view(String visitor, String worker, long total, String at) {
        return new CountedView("e-" + visitor + total, visitor, "analytics-api:8101", worker, 0, total, total,
                Instant.parse(at));
    }
}
