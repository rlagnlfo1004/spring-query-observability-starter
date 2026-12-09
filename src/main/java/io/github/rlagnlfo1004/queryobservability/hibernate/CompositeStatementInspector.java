package io.github.rlagnlfo1004.queryobservability.hibernate;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/**
 * 서비스가 이미 등록한 StatementInspector 를 먼저 실행하고, 그 결과에 스타터의 인스펙터를 적용한다. Hibernate 는 인스펙터를
 * 하나만 받으므로, 덮어쓰지 않으려면 둘을 하나로 묶어야 한다.
 *
 * 서비스의 인스펙터가 던진 예외는 삼키지 않는다. 스타터를 넣기 전과 똑같이 동작해야 하기 때문이다.
 */
public class CompositeStatementInspector implements StatementInspector {

    private static final long serialVersionUID = 1L;

    private final StatementInspector first;
    private final StatementInspector second;

    public CompositeStatementInspector(StatementInspector first, StatementInspector second) {
        this.first = first;
        this.second = second;
    }

    @Override
    public String inspect(String sql) {
        String inspected = first.inspect(sql);
        // Hibernate 의 계약: 인스펙터가 null 을 돌려주면 원래 SQL 을 쓴다.
        return second.inspect(inspected == null ? sql : inspected);
    }

    public StatementInspector first() {
        return first;
    }

    public StatementInspector second() {
        return second;
    }
}
