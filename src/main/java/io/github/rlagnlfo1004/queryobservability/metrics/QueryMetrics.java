package io.github.rlagnlfo1004.queryobservability.metrics;

import io.github.rlagnlfo1004.queryobservability.context.QueryType;

/** 쿼리 수와 N+1 을 기록하는 창구. Micrometer 가 없으면 아무것도 하지 않는 구현을 쓴다. */
public interface QueryMetrics {

    QueryMetrics NOOP = new QueryMetrics() {
    };

    /** Hibernate 가 문장 하나를 준비했다. 요청 밖 스레드의 문장도 포함한다. */
    default void recordStatement(QueryType type) {
    }

    /** 요청 하나가 끝났다. route 는 경로 템플릿이고, 없으면 "-" 다. */
    default void recordRequest(String method, String route, int queries) {
    }

    /** 요청 하나에서 N+1 을 찾았다. */
    default void recordNPlusOne(String method, String route) {
    }
}
