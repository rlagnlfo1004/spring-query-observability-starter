package io.github.rlagnlfo1004.queryobservability.context;

import io.github.rlagnlfo1004.queryobservability.comment.SqlCommentSanitizer;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 요청 하나 동안 실행된 쿼리를 모으는 컨텍스트. 요청을 처리하는 스레드 하나만 쓰므로 동기화하지 않는다.
 *
 * 경로 템플릿은 핸들러 매핑이 끝나야 정해진다. 그래서 값을 미리 받지 않고 Supplier 로 받아서 쿼리가 실행될 때마다 읽는다.
 * 서블릿 타입을 직접 참조하지 않는 이유는 웹이 아닌 애플리케이션에서도 이 클래스가 로딩되기 때문이다.
 */
public final class QueryContext {

    /** 한 요청에서 추적하는 서로 다른 SELECT 문장 수의 상한. */
    public static final int DEFAULT_MAX_TRACKED_STATEMENTS = 200;

    private final String method;
    private final Supplier<String> routeSupplier;
    private final int maxTrackedStatements;
    private final int[] counts = new int[QueryType.values().length];
    private final Map<String, int[]> selectCounts = new HashMap<>();

    private int total;
    private int maxRepeat;
    private String maxRepeatSql;
    private String commentRoute;
    private String comment;

    public QueryContext(String method, Supplier<String> routeSupplier) {
        this(method, routeSupplier, DEFAULT_MAX_TRACKED_STATEMENTS);
    }

    public QueryContext(String method, Supplier<String> routeSupplier, int maxTrackedStatements) {
        this.method = method;
        this.routeSupplier = routeSupplier;
        this.maxTrackedStatements = maxTrackedStatements;
    }

    /**
     * 쿼리 하나를 센다. SELECT 는 문자열별로 반복 횟수도 센다. Hibernate 가 만든 SQL 은 값이 ? 라서 문자열이 같으면 같은
     * 문장이다. 서로 다른 문장이 상한에 닿으면 새 문장은 더 추적하지 않는다. 이미 추적하던 문장과 전체 수는 계속 센다.
     */
    public void record(QueryType type, String sql) {
        total++;
        counts[type.ordinal()]++;
        if (type != QueryType.SELECT || sql == null) {
            return;
        }
        int[] count = selectCounts.get(sql);
        if (count == null) {
            if (selectCounts.size() >= maxTrackedStatements) {
                return;
            }
            count = new int[1];
            selectCounts.put(sql, count);
        }
        count[0]++;
        if (count[0] > maxRepeat) {
            maxRepeat = count[0];
            maxRepeatSql = sql;
        }
    }

    /**
     * 지금 시점의 SQL 주석. 경로 템플릿이 아직 없으면 null 이다. 같은 요청에서는 쿼리마다 같은 값이므로 한 번 만든 것을 다시 쓴다.
     */
    public String comment() {
        String route = route();
        if (route == null) {
            return null;
        }
        if (!Objects.equals(route, commentRoute)) {
            comment = SqlCommentSanitizer.comment(method, route);
            commentRoute = route;
        }
        return comment;
    }

    public String method() {
        return method;
    }

    /** 핸들러 매핑이 고른 경로 템플릿. 아직 정해지지 않았으면 null 이다. */
    public String route() {
        return routeSupplier.get();
    }

    public int total() {
        return total;
    }

    public int count(QueryType type) {
        return counts[type.ordinal()];
    }

    /** 가장 많이 반복된 SELECT 의 실행 횟수. SELECT 가 없었으면 0 이다. */
    public int maxRepeat() {
        return maxRepeat;
    }

    /** 가장 많이 반복된 SELECT 문장. SELECT 가 없었으면 null 이다. */
    public String maxRepeatSql() {
        return maxRepeatSql;
    }

    /** 추적 중인 서로 다른 SELECT 문장 수. */
    public int trackedStatements() {
        return selectCounts.size();
    }
}
