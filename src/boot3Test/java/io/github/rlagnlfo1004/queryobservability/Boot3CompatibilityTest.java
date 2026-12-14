package io.github.rlagnlfo1004.queryobservability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rlagnlfo1004.queryobservability.hibernate.Boot3StatementInspectorCustomizer;
import io.github.rlagnlfo1004.queryobservability.hibernate.QueryObservabilityStatementInspector;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sql.DataSource;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Spring Boot 3(Hibernate 6) 의존성만 있는 서비스에서 스타터가 동작하는지 확인한다. 서비스와 같은 방식(@EnableAutoConfiguration 이
 * AutoConfiguration.imports 를 읽는 방식)으로 띄우고, MeterRegistry 도 직접 만들지 않고 Actuator 의 자동 구성에 맡긴다.
 */
@SpringBootTest(classes = Boot3CompatibilityTest.Service.class, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.open-in-view=false" })
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@ExtendWith(OutputCaptureExtension.class)
class Boot3CompatibilityTest {

    private static final String ORDER_SQL = "select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=?";
    private static final List<String> JDBC_SQL = new CopyOnWriteArrayList<>();
    private static final List<String> SERVICE_SEEN = new CopyOnWriteArrayList<>();

    @Autowired
    private ApplicationContext context;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry registry;

    @BeforeEach
    void 기록을_비운다() {
        JDBC_SQL.clear();
        SERVICE_SEEN.clear();
    }

    @Test
    void Spring_Boot_3_에서_돌고_있다() {
        assertThat(SpringBootVersion.getVersion()).startsWith("3.");
        assertThat(context.getBeansOfType(QueryObservabilityBoot3HibernateAutoConfiguration.class)).hasSize(1);
        assertThat(context.getBeansOfType(Boot3StatementInspectorCustomizer.class)).hasSize(1);
    }

    @Test
    void 서비스의_인스펙터_결과에_메서드와_경로_템플릿을_주석으로_붙인다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        assertThat(SERVICE_SEEN).containsExactly(ORDER_SQL);
        assertThat(JDBC_SQL).containsExactly(ORDER_SQL + " /* GET /orders/[id] */");
    }

    @Test
    void 같은_SELECT_가_반복되면_N_플러스_1_경고와_지표를_남긴다(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/repeat/12")).andExpect(status().isOk());

        assertThat(output).contains(
                "query_n_plus_one method=GET route=/repeat/{times} total=12 repeat=12 sql=\"" + ORDER_SQL + "\"");
        assertThat(registry.get("query.observability.n.plus.one")
                .tag("method", "GET").tag("route", "/repeat/{times}").counter().count()).isEqualTo(1);
        assertThat(registry.get("query.observability.queries.per.request")
                .tag("route", "/repeat/{times}").summary().max()).isEqualTo(12);
        assertThat(registry.get("query.observability.statements").tag("type", "select").counter().count())
                .isGreaterThanOrEqualTo(12);
    }

    @Test
    void enabled_가_false_면_아무것도_등록하지_않는다() {
        new WebApplicationContextRunner().withUserConfiguration(AutoConfigured.class)
                .withPropertyValues("platform.query-observability.enabled=false")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean(QueryObservabilityStatementInspector.class)
                        .doesNotHaveBean(Boot3StatementInspectorCustomizer.class)
                        .doesNotHaveBean("queryObservabilityFilter"));
    }

    @Test
    void Hibernate_가_없는_서비스에서도_컨텍스트가_뜬다() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(QueryObservabilityAutoConfiguration.class,
                        QueryObservabilityBoot3HibernateAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.hibernate"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .doesNotHaveBean("queryObservabilityStatementInspector")
                        .doesNotHaveBean("queryObservabilityFilter"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigured {
    }

    /** 스타터를 넣기 전부터 자기 StatementInspector 를 쓰던 Spring Boot 3 서비스를 흉내 낸다. */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(OrderController.class)
    static class Service {

        @Bean
        HibernatePropertiesCustomizer serviceStatementInspector() {
            StatementInspector inspector = sql -> {
                SERVICE_SEEN.add(sql);
                return sql;
            };
            return properties -> properties.put("hibernate.session_factory.statement_inspector", inspector);
        }

        /** JDBC 드라이버에 실제로 넘어간 SQL 을 기록한다. */
        @Bean
        DataSource dataSource() {
            DataSource h2 = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true)
                    .build();
            return new DelegatingDataSource(h2) {
                @Override
                public Connection getConnection() throws SQLException {
                    return recording(super.getConnection());
                }
            };
        }

        private static Connection recording(Connection connection) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] { Connection.class }, (proxy, method, args) -> {
                        if (method.getName().equals("prepareStatement") && args[0] instanceof String sql) {
                            JDBC_SQL.add(sql);
                        }
                        try {
                            return method.invoke(connection, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }

    @RestController
    static class OrderController {

        private final EntityManager entityManager;

        OrderController(EntityManager entityManager) {
            this.entityManager = entityManager;
        }

        @GetMapping("/orders/{id}")
        String order(@PathVariable("id") Long id) {
            return String.valueOf(entityManager.find(Order.class, id));
        }

        /** 주문을 하나씩 조회해 같은 SELECT 를 반복한다. */
        @GetMapping("/repeat/{times}")
        String repeat(@PathVariable("times") int times) {
            for (long id = 1; id <= times; id++) {
                entityManager.find(Order.class, id);
            }
            return "ok";
        }
    }

    @Entity(name = "Order")
    @Table(name = "orders")
    static class Order {

        @Id
        private Long id;

        private Long memberId;
    }
}
