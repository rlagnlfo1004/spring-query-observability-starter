package io.github.rlagnlfo1004.queryobservability;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rlagnlfo1004.queryobservability.QueryObservabilityProperties.Comment.Position;
import io.github.rlagnlfo1004.queryobservability.hibernate.QueryObservabilityStatementInspector;
import io.github.rlagnlfo1004.queryobservability.hibernate.StatementInspectorCustomizer;
import io.github.rlagnlfo1004.queryobservability.metrics.MicrometerQueryMetrics;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import io.github.rlagnlfo1004.queryobservability.web.QueryObservabilityFilter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;

class QueryObservabilityAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(QueryObservabilityAutoConfiguration.class));

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(QueryObservabilityAutoConfiguration.class));

    @Test
    void 기본값이면_자동_설정이_켜진다() {
        runner.run(context -> assertThat(context).hasSingleBean(QueryObservabilityAutoConfiguration.class));
    }

    @Test
    void enabled_가_false_면_자동_설정이_꺼진다() {
        webRunner.withPropertyValues("platform.query-observability.enabled=false")
                .run(context -> assertThat(context)
                        .doesNotHaveBean(QueryObservabilityAutoConfiguration.class)
                        .doesNotHaveBean(HibernatePropertiesCustomizer.class)
                        .doesNotHaveBean(FilterRegistrationBean.class));
    }

    @Test
    void 기본값이면_인스펙터와_커스터마이저를_등록한다() {
        runner.run(context -> assertThat(context)
                .hasSingleBean(QueryObservabilityStatementInspector.class)
                .hasSingleBean(StatementInspectorCustomizer.class));
    }

    @Test
    void 프로퍼티의_기본값() {
        runner.run(context -> {
            QueryObservabilityProperties properties = context.getBean(QueryObservabilityProperties.class);
            assertThat(properties.getComment().isEnabled()).isTrue();
            assertThat(properties.getComment().getPosition()).isEqualTo(Position.APPEND);
            assertThat(properties.getNPlusOne().isEnabled()).isTrue();
            assertThat(properties.getNPlusOne().getThreshold()).isEqualTo(10);
            assertThat(properties.getMaxQueriesPerRequest()).isEqualTo(50);
            assertThat(properties.getExcludePrefixes()).containsExactly("/swagger-ui", "/v3/api-docs", "/actuator");
        });
    }

    @Test
    void 프로퍼티를_바꿀_수_있다() {
        runner.withPropertyValues(
                "platform.query-observability.comment.enabled=false",
                "platform.query-observability.comment.position=prepend",
                "platform.query-observability.n-plus-one.enabled=false",
                "platform.query-observability.n-plus-one.threshold=3",
                "platform.query-observability.max-queries-per-request=7",
                "platform.query-observability.exclude-prefixes=/internal,/health")
                .run(context -> {
                    QueryObservabilityProperties properties = context.getBean(QueryObservabilityProperties.class);
                    assertThat(properties.getComment().isEnabled()).isFalse();
                    assertThat(properties.getComment().getPosition()).isEqualTo(Position.PREPEND);
                    assertThat(properties.getNPlusOne().isEnabled()).isFalse();
                    assertThat(properties.getNPlusOne().getThreshold()).isEqualTo(3);
                    assertThat(properties.getMaxQueriesPerRequest()).isEqualTo(7);
                    assertThat(properties.getExcludePrefixes()).containsExactly("/internal", "/health");
                });
    }

    @Test
    void Hibernate_가_없는_서비스에서도_컨텍스트가_뜨고_아무것도_등록하지_않는다() {
        webRunner.withClassLoader(new FilteredClassLoader("org.hibernate"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(QueryObservabilityAutoConfiguration.class)
                        .doesNotHaveBean(FilterRegistrationBean.class)
                        .doesNotHaveBean(QueryMetrics.class));
    }

    @Test
    void 스프링_부트의_Hibernate_모듈이_없으면_인스펙터를_등록하지_않는다() {
        runner.withClassLoader(new FilteredClassLoader("org.springframework.boot.hibernate"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(QueryObservabilityStatementInspector.class)
                        .doesNotHaveBean(StatementInspectorCustomizer.class));
    }

    @Test
    void 서블릿_웹_앱이면_필터를_로깅_필터_바로_안쪽_순서로_등록한다() {
        webRunner.run(context -> {
            assertThat(context).hasBean("queryObservabilityFilter");
            FilterRegistrationBean<?> registration = context.getBean("queryObservabilityFilter",
                    FilterRegistrationBean.class);
            assertThat(registration.getFilter()).isInstanceOf(QueryObservabilityFilter.class);
            assertThat(registration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 10);
        });
    }

    @Test
    void 서블릿_웹_앱이_아니면_필터를_만들지_않는다() {
        runner.run(context -> assertThat(context)
                .doesNotHaveBean(FilterRegistrationBean.class)
                .hasSingleBean(QueryObservabilityStatementInspector.class));
    }

    @Test
    void MeterRegistry_빈이_있으면_Micrometer_지표를_등록한다() {
        runner.withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .run(context -> assertThat(context.getBean(QueryMetrics.class))
                        .isInstanceOf(MicrometerQueryMetrics.class));
    }

    @Test
    void MeterRegistry_빈이_없으면_지표_빈을_만들지_않는다() {
        runner.run(context -> assertThat(context).doesNotHaveBean(QueryMetrics.class));
    }

    @Test
    void Micrometer_가_클래스패스에_없어도_컨텍스트가_뜬다() {
        webRunner.withClassLoader(new FilteredClassLoader("io.micrometer"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(QueryMetrics.class)
                        .hasSingleBean(QueryObservabilityStatementInspector.class)
                        .hasBean("queryObservabilityFilter"));
    }

    @Test
    void 서비스가_QueryMetrics_를_직접_등록하면_스타터의_지표는_물러난다() {
        QueryMetrics custom = new QueryMetrics() {
        };
        runner.withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean(QueryMetrics.class, () -> custom)
                .run(context -> assertThat(context.getBean(QueryMetrics.class)).isSameAs(custom));
    }

    @Test
    void threshold_가_1_이하면_시작할_때_실패한다() {
        runner.withPropertyValues("platform.query-observability.n-plus-one.threshold=1")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("platform.query-observability.n-plus-one.threshold=0")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 쿼리_수_상한이_0_이하면_시작할_때_실패한다() {
        runner.withPropertyValues("platform.query-observability.max-queries-per-request=0")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 주석_위치가_append_나_prepend_가_아니면_시작할_때_실패한다() {
        runner.withPropertyValues("platform.query-observability.comment.position=middle")
                .run(context -> assertThat(context).hasFailed());
    }
}
