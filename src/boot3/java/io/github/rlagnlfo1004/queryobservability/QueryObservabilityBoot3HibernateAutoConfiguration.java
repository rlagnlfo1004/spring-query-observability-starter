package io.github.rlagnlfo1004.queryobservability;

import io.github.rlagnlfo1004.queryobservability.hibernate.Boot3StatementInspectorCustomizer;
import io.github.rlagnlfo1004.queryobservability.hibernate.QueryObservabilityStatementInspector;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot 3 에서 StatementInspector 를 Hibernate 에 등록한다.
 *
 * Boot 3 는 HibernatePropertiesCustomizer 를 org.springframework.boot.autoconfigure.orm.jpa 패키지에 두고, Boot 4 는
 * org.springframework.boot.hibernate.autoconfigure 로 옮겼다. 이 클래스는 Boot 3 의존성으로 따로 컴파일해 같은 jar 에 넣는다.
 * 조건은 클래스 이름으로만 걸어서 Boot 4 에서는 이 클래스를 읽지 않고 건너뛴다. Boot 4 쪽은
 * QueryObservabilityAutoConfiguration 이 맡는다.
 */
@AutoConfiguration(
        after = QueryObservabilityAutoConfiguration.class,
        beforeName = "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration")
@ConditionalOnProperty(prefix = "platform.query-observability", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnClass(name = {
        "org.hibernate.resource.jdbc.spi.StatementInspector",
        "org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer" })
@ConditionalOnMissingClass("org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer")
public class QueryObservabilityBoot3HibernateAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public QueryObservabilityStatementInspector queryObservabilityStatementInspector(
            QueryObservabilityProperties properties, ObjectProvider<QueryMetrics> metrics) {
        return new QueryObservabilityStatementInspector(properties.getComment().isEnabled(),
                properties.getComment().getPosition(), metrics.getIfAvailable(() -> QueryMetrics.NOOP));
    }

    /** 서비스가 이미 StatementInspector 를 등록했으면 덮어쓰지 않고 이어 붙인다. 서비스의 커스터마이저보다 뒤에 실행된다. */
    @Bean
    @ConditionalOnMissingBean(name = "queryObservabilityStatementInspectorCustomizer")
    public Boot3StatementInspectorCustomizer queryObservabilityStatementInspectorCustomizer(
            QueryObservabilityStatementInspector inspector) {
        return new Boot3StatementInspectorCustomizer(inspector);
    }
}
