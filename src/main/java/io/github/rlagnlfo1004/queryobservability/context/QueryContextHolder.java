package io.github.rlagnlfo1004.queryobservability.context;

/**
 * 요청 스레드에 QueryContext 를 묶어 둔다. 필터가 열고 닫으며, StatementInspector 가 읽는다.
 *
 * 자식 스레드로 넘기지 않는다(InheritableThreadLocal 을 쓰지 않는다). &#64;Async 나 스케줄러 스레드의 쿼리는 요청의 쿼리 수에
 * 넣지 않고 주석도 붙이지 않는다.
 */
public final class QueryContextHolder {

    private static final ThreadLocal<QueryContext> CURRENT = new ThreadLocal<>();

    private QueryContextHolder() {
    }

    public static void open(QueryContext context) {
        CURRENT.set(context);
    }

    /** 이 스레드의 컨텍스트. 요청 밖이면 null 이다. */
    public static QueryContext current() {
        return CURRENT.get();
    }

    /** 컨텍스트를 떼어 내고 돌려준다. 톰캣은 스레드를 재사용하므로 반드시 finally 에서 부른다. */
    public static QueryContext close() {
        QueryContext context = CURRENT.get();
        CURRENT.remove();
        return context;
    }
}
