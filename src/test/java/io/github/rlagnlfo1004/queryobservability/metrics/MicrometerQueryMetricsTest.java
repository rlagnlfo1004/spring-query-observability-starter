package io.github.rlagnlfo1004.queryobservability.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class MicrometerQueryMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MicrometerQueryMetrics metrics = new MicrometerQueryMetrics(registry);

    @Test
    void 문장_수를_유형_태그로_센다() {
        metrics.recordStatement(QueryType.SELECT);
        metrics.recordStatement(QueryType.SELECT);
        metrics.recordStatement(QueryType.OTHER);

        assertThat(registry.get("query.observability.statements").tag("type", "select").counter().count()).isEqualTo(2);
        assertThat(registry.get("query.observability.statements").tag("type", "other").counter().count()).isEqualTo(1);
        assertThat(registry.get("query.observability.statements").tag("type", "delete").counter().count()).isZero();
    }

    @Test
    void 요청별_쿼리_수를_분포로_기록한다() {
        metrics.recordRequest("GET", "/orders/{id}", 3);
        metrics.recordRequest("GET", "/orders/{id}", 5);

        var summary = registry.get("query.observability.queries.per.request")
                .tag("method", "GET").tag("route", "/orders/{id}").summary();
        assertThat(summary.count()).isEqualTo(2);
        assertThat(summary.totalAmount()).isEqualTo(8);
        assertThat(summary.max()).isEqualTo(5);
    }

    @Test
    void N_플러스_1_을_요청_단위로_센다() {
        metrics.recordNPlusOne("GET", "/orders");

        assertThat(registry.get("query.observability.n.plus.one")
                .tag("method", "GET").tag("route", "/orders").counter().count()).isEqualTo(1);
    }
}
