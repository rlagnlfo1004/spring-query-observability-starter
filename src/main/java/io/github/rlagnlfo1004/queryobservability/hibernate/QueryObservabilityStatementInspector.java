package io.github.rlagnlfo1004.queryobservability.hibernate;

import io.github.rlagnlfo1004.queryobservability.QueryObservabilityProperties.Comment.Position;
import io.github.rlagnlfo1004.queryobservability.context.QueryContext;
import io.github.rlagnlfo1004.queryobservability.context.QueryContextHolder;
import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hibernate 가 SQL 을 준비할 때마다 불린다. 두 가지를 한다.
 *
 * 1. 요청 컨텍스트에 쿼리를 센다(전체, 유형별, 같은 SELECT 의 반복 횟수).
 * 2. SQL 에 출처 주석을 붙인다: {@code select ... /* GET /orders/[id] *&#47;}
 *
 * 요청 컨텍스트가 없는 스레드(스케줄러, &#64;Async)의 SQL 과 경로 템플릿이 아직 정해지지 않은 시점의 SQL 은 그대로 돌려준다.
 * 이 안에서 예외가 나면 삼키고 받은 SQL 을 그대로 돌려준다. 관측 때문에 쿼리가 실패하면 안 되기 때문이다.
 *
 * 준비 시점에 불리므로 실행 시간은 알 수 없다. 그래서 실행 시간 지표는 만들지 않는다.
 */
public class QueryObservabilityStatementInspector implements StatementInspector {

    private static final long serialVersionUID = 1L;
    private static final Logger internal = LoggerFactory.getLogger(QueryObservabilityStatementInspector.class);

    private final boolean commentEnabled;
    private final Position position;
    private final transient QueryMetrics metrics;

    public QueryObservabilityStatementInspector(boolean commentEnabled, Position position, QueryMetrics metrics) {
        this.commentEnabled = commentEnabled;
        this.position = position;
        this.metrics = metrics;
    }

    @Override
    public String inspect(String sql) {
        if (sql == null) {
            return null;
        }
        try {
            return observe(sql);
        } catch (RuntimeException e) {
            internal.debug("쿼리를 관측하지 못했습니다 error={}", e.toString());
            return sql;
        }
    }

    private String observe(String sql) {
        QueryType type = QueryType.of(sql);
        if (metrics != null) {
            metrics.recordStatement(type);
        }
        QueryContext context = QueryContextHolder.current();
        if (context == null) {
            return sql;
        }
        // 주석을 붙이기 전의 SQL 로 센다. 주석까지 넣으면 로그의 sql 필드가 길어질 뿐이다.
        context.record(type, sql);
        if (!commentEnabled) {
            return sql;
        }
        String comment = context.comment();
        if (comment == null) {
            return sql;
        }
        return position == Position.PREPEND ? comment + ' ' + sql : sql + ' ' + comment;
    }
}
