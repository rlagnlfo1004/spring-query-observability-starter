package io.github.rlagnlfo1004.queryobservability.web;

import io.github.rlagnlfo1004.queryobservability.QueryObservabilityProperties;
import io.github.rlagnlfo1004.queryobservability.context.QueryContext;
import io.github.rlagnlfo1004.queryobservability.context.QueryContextHolder;
import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * 요청마다 쿼리 컨텍스트를 열고 닫는 필터다.
 *
 * 1. 체인에 들어가기 전에 스레드에 QueryContext 를 묶는다. 이후 이 스레드에서 Hibernate 가 준비하는 SQL 이 여기에 세어진다.
 * 2. 경로 템플릿은 핸들러 매핑이 끝나야 정해진다. 그래서 컨텍스트에는 요청 속성을 읽는 Supplier 를 넘긴다.
 * 3. 요청이 끝나면 finally 에서 컨텍스트를 떼어 내고, N+1 과 쿼리 수를 판정해 경고를 한 줄만 남긴다.
 *
 * 판정과 로그에서 예외가 나도 삼킨다. 관측 때문에 요청이 실패하면 안 되기 때문이다.
 */
public class QueryObservabilityFilter extends OncePerRequestFilter {

    /** 쿼리 경고 전용 로거 이름. 서비스는 이 이름으로 레벨을 따로 조절할 수 있다. */
    public static final String QUERY_LOGGER = "io.github.rlagnlfo1004.queryobservability.query";

    private static final Logger log = LoggerFactory.getLogger(QUERY_LOGGER);
    private static final Logger internal = LoggerFactory.getLogger(QueryObservabilityFilter.class);
    private static final int SQL_LOG_LENGTH = 200;
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS",
            "TRACE");

    private final QueryObservabilityProperties properties;
    private final QueryMetrics metrics;

    public QueryObservabilityFilter(QueryObservabilityProperties properties, QueryMetrics metrics) {
        this.properties = properties;
        this.metrics = metrics;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        for (String prefix : properties.getExcludePrefixes()) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        QueryContextHolder.open(new QueryContext(method(request), () -> route(request)));
        try {
            chain.doFilter(request, response);
        } finally {
            QueryContext context = QueryContextHolder.close();
            reportSafely(context);
        }
    }

    private void reportSafely(QueryContext context) {
        try {
            if (context != null) {
                report(context);
            }
        } catch (RuntimeException e) {
            internal.warn("쿼리 수를 판정하지 못했습니다 error={}", e.toString());
        }
    }

    /** 경고는 한 요청에 한 줄만 남긴다. N+1 이면 그 줄에 전체 수가 들어 있으므로 query_count_high 는 남기지 않는다. */
    private void report(QueryContext context) {
        String method = context.method();
        String route = context.route();
        String routeTag = route == null ? "-" : route;
        int total = context.total();
        metrics.recordRequest(method, routeTag, total);

        QueryObservabilityProperties.NPlusOne nPlusOne = properties.getNPlusOne();
        if (nPlusOne.isEnabled() && context.maxRepeat() >= nPlusOne.getThreshold()) {
            metrics.recordNPlusOne(method, routeTag);
            log.warn("query_n_plus_one method={} route={} total={} repeat={} sql={}", method,
                    Logfmt.value(routeTag), total, context.maxRepeat(),
                    Logfmt.sql(context.maxRepeatSql(), SQL_LOG_LENGTH));
        } else if (total > properties.getMaxQueriesPerRequest()) {
            log.warn("query_count_high method={} route={} total={} select={} insert={} update={} delete={}", method,
                    Logfmt.value(routeTag), total, context.count(QueryType.SELECT), context.count(QueryType.INSERT),
                    context.count(QueryType.UPDATE), context.count(QueryType.DELETE));
        }
    }

    /** 표준 메서드가 아니면 OTHER 로 묶는다. 메서드는 지표 태그와 SQL 주석에 들어가므로 임의의 값을 그대로 쓰지 않는다. */
    private static String method(HttpServletRequest request) {
        String method = request.getMethod();
        return method != null && METHODS.contains(method) ? method : "OTHER";
    }

    /** 핸들러 매핑이 고른 경로 템플릿(/orders/{id}). 매핑 전이면 null 이다. 실제 URI 는 쓰지 않는다. */
    private static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? null : pattern.toString();
    }
}
