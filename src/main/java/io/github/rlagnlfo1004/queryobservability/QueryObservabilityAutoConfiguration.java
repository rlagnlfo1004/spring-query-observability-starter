package io.github.rlagnlfo1004.queryobservability;

import io.github.rlagnlfo1004.queryobservability.hibernate.QueryObservabilityStatementInspector;
import io.github.rlagnlfo1004.queryobservability.hibernate.StatementInspectorCustomizer;
import io.github.rlagnlfo1004.queryobservability.metrics.MicrometerQueryMetrics;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import io.github.rlagnlfo1004.queryobservability.web.QueryObservabilityFilter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 의존성만 추가하면 켜지는 자동 구성이다. platform.query-observability.enabled=false 면 아무 빈도 만들지 않는다.
 *
 * Hibernate 가 클래스패스에 없으면 전체가 꺼진다. Hibernate, 서블릿, Micrometer 타입을 참조하는 빈은 중첩 설정 클래스로 나누어,
 * 그 클래스가 없는 서비스에서는 로딩되지 않게 했다. 서비스가 같은 타입의 빈을 직접 등록하면 스타터의 빈은 물러난다
 * (ConditionalOnMissingBean).
 *
 * 자동 구성 순서는 Micrometer 의 MeterRegistry 가 만들어진 뒤, Hibernate JPA 자동 구성이 커스터마이저를 모으기 전으로 잡는다.
 * 클래스 이름을 문자열로 적은 이유는 그 모듈이 없는 서비스에서도 이 클래스가 로딩되게 하기 위해서다. Spring Boot 3 와 4 는 이
 * 클래스들의 패키지가 달라서 두 이름을 모두 적는다. 클래스패스에 없는 이름은 무시된다.
 *
 * Spring Boot 3 의 인스펙터 등록은 QueryObservabilityBoot3HibernateAutoConfiguration 이 맡는다.
 */
@AutoConfiguration(
        afterName = {
                "org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration",
                "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration",
                "org.springframework.boot.actuate.autoconfigure.metrics.MetricsAutoConfiguration",
                "org.springframework.boot.actuate.autoconfigure.metrics.CompositeMeterRegistryAutoConfiguration" },
        beforeName = {
                "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
                "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration" })
@EnableConfigurationProperties(QueryObservabilityProperties.class)
@ConditionalOnProperty(prefix = "platform.query-observability", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnClass(name = "org.hibernate.resource.jdbc.spi.StatementInspector")
public class QueryObservabilityAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class MetricsConfiguration {

        @Bean
        @ConditionalOnBean(MeterRegistry.class)
        @ConditionalOnMissingBean(QueryMetrics.class)
        public QueryMetrics micrometerQueryMetrics(MeterRegistry registry) {
            return new MicrometerQueryMetrics(registry);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "org.hibernate.resource.jdbc.spi.StatementInspector",
            "org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer" })
    static class HibernateConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public QueryObservabilityStatementInspector queryObservabilityStatementInspector(
                QueryObservabilityProperties properties, ObjectProvider<QueryMetrics> metrics) {
            return new QueryObservabilityStatementInspector(properties.getComment().isEnabled(),
                    properties.getComment().getPosition(), metrics.getIfAvailable(() -> QueryMetrics.NOOP));
        }

        /**
         * 서비스가 이미 StatementInspector 를 등록했으면 덮어쓰지 않고 이어 붙인다. 커스터마이저 자체의 순서가 가장 낮아서
         * (Ordered.LOWEST_PRECEDENCE) 서비스의 커스터마이저보다 뒤에 실행된다.
         */
        @Bean
        @ConditionalOnMissingBean(name = "queryObservabilityStatementInspectorCustomizer")
        public StatementInspectorCustomizer queryObservabilityStatementInspectorCustomizer(
                QueryObservabilityStatementInspector inspector) {
            return new StatementInspectorCustomizer(inspector);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "org.springframework.web.servlet.HandlerMapping")
    static class ServletConfiguration {

        /** 로깅 스타터의 필터(HIGHEST_PRECEDENCE) 바로 안쪽에 둔다. 경고 로그에 요청 ID 가 붙고, 시큐리티 필터의 쿼리도 세어진다. */
        @Bean
        @ConditionalOnMissingBean(name = "queryObservabilityFilter")
        public FilterRegistrationBean<QueryObservabilityFilter> queryObservabilityFilter(
                QueryObservabilityProperties properties, ObjectProvider<QueryMetrics> metrics) {
            QueryObservabilityFilter filter = new QueryObservabilityFilter(properties,
                    metrics.getIfAvailable(() -> QueryMetrics.NOOP));
            FilterRegistrationBean<QueryObservabilityFilter> registration = new FilterRegistrationBean<>(filter);
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
            return registration;
        }
    }
}
