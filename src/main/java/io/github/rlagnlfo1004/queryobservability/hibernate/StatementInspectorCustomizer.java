package io.github.rlagnlfo1004.queryobservability.hibernate;

import java.util.Map;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.core.Ordered;
import org.springframework.util.ClassUtils;

/**
 * Hibernate 설정의 {@code hibernate.session_factory.statement_inspector} 에 스타터의 인스펙터를 넣는다.
 *
 * 서비스가 이미 같은 키에 값을 넣었으면 덮어쓰지 않고 이어 붙인다. 값은 인스턴스, Class, 클래스 이름 문자열 중 하나일 수 있다
 * (Hibernate 가 세 가지를 모두 받는다). 기존 인스펙터를 먼저 실행하고 그 결과에 스타터의 인스펙터를 적용한다.
 *
 * 순서를 가장 낮게 잡아 다른 커스터마이저보다 뒤에 실행한다. 서비스의 커스터마이저가 먼저 값을 넣어야 그 값을 볼 수 있기
 * 때문이다. 기존 값을 인스펙터로 만들지 못하면 그 값을 그대로 두고 스타터의 인스펙터는 넣지 않는다.
 */
public class StatementInspectorCustomizer implements HibernatePropertiesCustomizer, Ordered {

    /** org.hibernate.cfg.JdbcSettings.STATEMENT_INSPECTOR 와 같은 값이다. */
    public static final String STATEMENT_INSPECTOR = "hibernate.session_factory.statement_inspector";

    private static final Logger log = LoggerFactory.getLogger(StatementInspectorCustomizer.class);

    private final StatementInspector inspector;

    public StatementInspectorCustomizer(StatementInspector inspector) {
        this.inspector = inspector;
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        Object existing = hibernateProperties.get(STATEMENT_INSPECTOR);
        if (existing == null || (existing instanceof String name && name.isBlank())) {
            hibernateProperties.put(STATEMENT_INSPECTOR, inspector);
            return;
        }
        if (existing == inspector
                || (existing instanceof CompositeStatementInspector composite && composite.second() == inspector)) {
            return;
        }
        try {
            hibernateProperties.put(STATEMENT_INSPECTOR, new CompositeStatementInspector(resolve(existing), inspector));
        } catch (Exception | LinkageError e) {
            log.warn("기존 StatementInspector 를 읽지 못해 쿼리 관측을 붙이지 않습니다 existing={} error={}", existing,
                    e.toString());
        }
    }

    private static StatementInspector resolve(Object existing) throws ClassNotFoundException {
        if (existing instanceof StatementInspector instance) {
            return instance;
        }
        Class<?> type = existing instanceof Class<?> c ? c
                : ClassUtils.forName(existing.toString().strip(), ClassUtils.getDefaultClassLoader());
        if (!StatementInspector.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(type.getName() + " 은 StatementInspector 가 아닙니다");
        }
        return (StatementInspector) BeanUtils.instantiateClass(type);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
