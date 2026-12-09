package io.github.rlagnlfo1004.queryobservability.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.rlagnlfo1004.queryobservability.context.QueryContextHolder;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 설정을 한 줄도 쓰지 않은 서비스에 스타터를 넣었을 때의 동작을 실제 JPA 와 H2 로 검증한다. 서비스는 자기 StatementInspector 를
 * 이미 등록해 둔 상태다.
 */
@SpringBootTest(properties = { "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.open-in-view=false" })
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class QueryObservabilityIntegrationTest {

    private static final String ORDER_SQL = "select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=?";
    private static final String ITEMS_SQL =
            "select i1_0.order_id,i1_0.id,i1_0.name from order_items i1_0 where i1_0.order_id=?";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderService orderService;

    @Autowired
    private MeterRegistry registry;

    @BeforeEach
    void 기록을_비운다() {
        SampleInfrastructure.JDBC_SQL.clear();
        ServiceInspector.SEEN.clear();
    }

    @Test
    void 실행된_SQL_뒤에_메서드와_경로_템플릿이_주석으로_붙는다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk()).andExpect(jsonPath("$.memberId").value(3));

        assertThat(SampleInfrastructure.JDBC_SQL).containsExactly(ORDER_SQL + " /* GET /orders/[id] */");
    }

    @Test
    void 실제_URI_는_SQL_에_들어가지_않아_요청이_달라도_SQL_문자열이_같다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());
        mockMvc.perform(get("/orders/7")).andExpect(status().isOk());

        assertThat(SampleInfrastructure.JDBC_SQL).hasSize(2);
        assertThat(SampleInfrastructure.JDBC_SQL.get(0)).isEqualTo(SampleInfrastructure.JDBC_SQL.get(1));
        assertThat(SampleInfrastructure.JDBC_SQL).noneMatch(sql -> sql.contains("/orders/3") || sql.contains("{"));
    }

    @Test
    void N_플러스_1_이_나는_요청은_경고_한_줄을_남긴다(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/orders")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(OrderService.ORDER_COUNT))
                .andExpect(jsonPath("$[0].itemCount").value(2));

        assertThat(output).contains(
                "query_n_plus_one method=GET route=/orders total=13 repeat=12 sql=\"" + ITEMS_SQL + "\"");
        assertThat(output).doesNotContain("query_count_high");
        assertThat(output.getOut().lines().filter(line -> line.contains("query_n_plus_one"))).hasSize(1);
        assertThat(SampleInfrastructure.JDBC_SQL).hasSize(13).allMatch(sql -> sql.endsWith(" /* GET /orders */"));
    }

    @Test
    void N_플러스_1_이_아닌_요청은_경고를_남기지_않는다(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        assertThat(output).doesNotContain("query_n_plus_one", "query_count_high");
    }

    @Test
    void 지표가_MeterRegistry_에_기록된다() throws Exception {
        double selectsBefore = registry.get("query.observability.statements").tag("type", "select").counter().count();

        mockMvc.perform(get("/orders")).andExpect(status().isOk());
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        assertThat(registry.get("query.observability.statements").tag("type", "select").counter().count()
                - selectsBefore).isEqualTo(14);
        // 시작할 때 넣은 주문 12건과 항목 24건이다. 요청 밖 스레드의 문장도 이 카운터에는 들어간다.
        assertThat(registry.get("query.observability.statements").tag("type", "insert").counter().count())
                .isEqualTo(36);
        assertThat(registry.get("query.observability.queries.per.request")
                .tag("method", "GET").tag("route", "/orders").summary().max()).isEqualTo(13);
        assertThat(registry.get("query.observability.queries.per.request")
                .tag("method", "GET").tag("route", "/orders/{id}").summary().max()).isEqualTo(1);
        assertThat(registry.get("query.observability.n.plus.one")
                .tag("method", "GET").tag("route", "/orders").counter().count()).isGreaterThanOrEqualTo(1);
        assertThat(registry.find("query.observability.n.plus.one").tag("route", "/orders/{id}").counter()).isNull();
        assertThat(registry.getMeters()).noneMatch(meter -> meter.getId().getTags().stream()
                .anyMatch(tag -> tag.getValue().contains("/orders/3") || tag.getValue().contains("select")
                        && !tag.getKey().equals("type")));
    }

    @Test
    void 서비스가_등록한_기존_StatementInspector_가_계속_실행된다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        // 서비스의 인스펙터가 먼저 실행되어 주석이 붙기 전의 SQL 을 보고, 그 뒤에 스타터가 주석을 붙인다.
        assertThat(ServiceInspector.SEEN).containsExactly(ORDER_SQL);
        assertThat(SampleInfrastructure.JDBC_SQL).containsExactly(ORDER_SQL + " /* GET /orders/[id] */");
    }

    @Test
    void 요청이_없는_스레드의_SQL_은_바뀌지_않는다(CapturedOutput output) {
        orderService.find(3L);
        orderService.findAllWithItemCount();

        assertThat(SampleInfrastructure.JDBC_SQL).hasSize(14).noneMatch(sql -> sql.contains("/*"));
        assertThat(SampleInfrastructure.JDBC_SQL.get(0)).isEqualTo(ORDER_SQL);
        assertThat(output).doesNotContain("query_n_plus_one");
    }

    @Test
    void Hibernate_를_거치지_않는_JdbcTemplate_쿼리는_대상이_아니다() throws Exception {
        mockMvc.perform(get("/orders/count")).andExpect(status().isOk());

        assertThat(SampleInfrastructure.JDBC_SQL).containsExactly("select count(*) from orders where member_id > ?");
        assertThat(registry.get("query.observability.queries.per.request")
                .tag("method", "GET").tag("route", "/orders/count").summary().max()).isZero();
    }

    @Test
    void 요청이_끝나면_스레드에_컨텍스트가_남지_않는다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        assertThat(QueryContextHolder.current()).isNull();
    }

    @Test
    void 매핑되지_않은_경로의_요청도_그대로_처리된다() throws Exception {
        mockMvc.perform(get("/no-such-path/1")).andExpect(status().isNotFound());

        // 컨트롤러에 매핑되지 않은 경로는 스프링 MVC 의 정적 리소스 핸들러(/**)가 받는다. 실제 URI 는 태그가 되지 않는다.
        assertThat(registry.get("query.observability.queries.per.request")
                .tag("method", "GET").tag("route", "/**").summary().count()).isGreaterThanOrEqualTo(1);
        assertThat(registry.find("query.observability.queries.per.request").summaries())
                .noneMatch(summary -> summary.getId().getTag("route").contains("no-such-path"));
    }

    /** 서비스가 스타터를 넣기 전부터 쓰던 인스펙터라고 가정한다. 받은 SQL 을 기록만 하고 그대로 돌려준다. */
    static class ServiceInspector implements StatementInspector {

        static final List<String> SEEN = new CopyOnWriteArrayList<>();

        @Override
        public String inspect(String sql) {
            SEEN.add(sql);
            return sql;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ServiceConfiguration {

        @Bean
        HibernatePropertiesCustomizer serviceStatementInspector() {
            return properties -> properties.put("hibernate.session_factory.statement_inspector", new ServiceInspector());
        }
    }
}
