package io.github.rlagnlfo1004.queryobservability.metrics;

import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;

/**
 * Micrometer 지표. Prometheus 에서는 query_observability_statements_total, query_observability_queries_per_request,
 * query_observability_n_plus_one_total 로 보인다. route 태그에는 경로 템플릿만 넣는다. 실제 URI 나 SQL 이 태그가 되면 시계열
 * 수가 끝없이 늘어나기 때문이다.
 */
public class MicrometerQueryMetrics implements QueryMetrics {

    private final MeterRegistry registry;
    private final Map<QueryType, Counter> statements = new EnumMap<>(QueryType.class);

    public MicrometerQueryMetrics(MeterRegistry registry) {
        this.registry = registry;
        // 쿼리마다 불리는 경로이므로 카운터를 미리 만들어 둔다.
        for (QueryType type : QueryType.values()) {
            statements.put(type, Counter.builder("query.observability.statements")
                    .description("Hibernate 가 준비한 SQL 문장 수")
                    .tag("type", type.tag())
                    .register(registry));
        }
    }

    @Override
    public void recordStatement(QueryType type) {
        statements.get(type).increment();
    }

    @Override
    public void recordRequest(String method, String route, int queries) {
        DistributionSummary.builder("query.observability.queries.per.request")
                .description("요청 하나에서 실행한 쿼리 수")
                .tag("method", method)
                .tag("route", route)
                .register(registry)
                .record(queries);
    }

    @Override
    public void recordNPlusOne(String method, String route) {
        Counter.builder("query.observability.n.plus.one")
                .description("N+1 이 감지된 요청 수")
                .tag("method", method)
                .tag("route", route)
                .register(registry)
                .increment();
    }
}
