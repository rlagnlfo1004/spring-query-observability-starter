package io.github.rlagnlfo1004.queryobservability.hibernate;

import java.util.Map;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.core.Ordered;

/**
 * Spring Boot 3 에서 스타터의 인스펙터를 Hibernate 설정에 넣는다. 넣는 규칙은 StatementInspectorRegistrar 에 있다.
 *
 * 순서를 가장 낮게 잡아 다른 커스터마이저보다 뒤에 실행한다. 서비스의 커스터마이저가 먼저 값을 넣어야 그 값을 볼 수 있기
 * 때문이다.
 */
public class Boot3StatementInspectorCustomizer implements HibernatePropertiesCustomizer, Ordered {

    private final StatementInspectorRegistrar registrar;

    public Boot3StatementInspectorCustomizer(StatementInspector inspector) {
        this.registrar = new StatementInspectorRegistrar(inspector);
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        registrar.register(hibernateProperties);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
