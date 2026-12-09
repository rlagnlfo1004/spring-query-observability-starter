package io.github.rlagnlfo1004.queryobservability.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rlagnlfo1004.queryobservability.QueryObservabilityProperties;
import io.github.rlagnlfo1004.queryobservability.context.QueryContext;
import io.github.rlagnlfo1004.queryobservability.context.QueryContextHolder;
import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

@ExtendWith(OutputCaptureExtension.class)
class QueryObservabilityFilterTest {

    private static final String ITEMS_SQL = "select i1_0.id from order_items i1_0 where i1_0.order_id=?";

    private final QueryObservabilityProperties properties = new QueryObservabilityProperties();
    private final RecordingMetrics metrics = new RecordingMetrics();
    private final QueryObservabilityFilter filter = new QueryObservabilityFilter(properties, metrics);

    @Test
    void 요청_동안에만_컨텍스트가_열려_있다() throws Exception {
        AtomicReference<QueryContext> during = new AtomicReference<>();

        run("GET", "/orders/1", "/orders/{id}", () -> during.set(QueryContextHolder.current()));

        assertThat(during.get()).isNotNull();
        assertThat(during.get().method()).isEqualTo("GET");
        assertThat(QueryContextHolder.current()).isNull();
    }

    @Test
    void 경로_템플릿은_핸들러_매핑_뒤에_읽는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/orders/1");
        List<String> comments = new ArrayList<>();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            comments.add(QueryContextHolder.current().comment());
            req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/orders/{id}");
            comments.add(QueryContextHolder.current().comment());
        });

        assertThat(comments).containsExactly(null, "/* GET /orders/[id] */");
    }

    @Test
    void 제외한_경로는_컨텍스트를_열지_않는다() throws Exception {
        AtomicReference<QueryContext> during = new AtomicReference<>(new QueryContext("GET", () -> null));

        run("GET", "/actuator/health", null, () -> during.set(QueryContextHolder.current()));

        assertThat(during.get()).isNull();
        assertThat(metrics.requests).isEmpty();
    }

    @Test
    void 체인에서_예외가_나도_컨텍스트를_닫고_예외는_그대로_던진다() {
        assertThatThrownBy(() -> run("GET", "/orders", "/orders", () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(QueryContextHolder.current()).isNull();
    }

    @Test
    void 같은_SELECT_가_기준_이상_반복되면_N_플러스_1_경고를_남긴다(CapturedOutput output) throws Exception {
        run("GET", "/orders", "/orders", () -> {
            record(QueryType.SELECT, "select o1_0.id from orders o1_0", 1);
            record(QueryType.SELECT, ITEMS_SQL, 10);
        });

        assertThat(output).contains("query_n_plus_one method=GET route=/orders total=11 repeat=10 sql=\"" + ITEMS_SQL
                + "\"");
        assertThat(metrics.nPlusOne).containsExactly("GET /orders");
    }

    @Test
    void 기준보다_적게_반복되면_경고하지_않는다(CapturedOutput output) throws Exception {
        run("GET", "/orders", "/orders", () -> record(QueryType.SELECT, ITEMS_SQL, 9));

        assertThat(output).doesNotContain("query_n_plus_one", "query_count_high");
        assertThat(metrics.nPlusOne).isEmpty();
        assertThat(metrics.requests).containsExactly("GET /orders 9");
    }

    @Test
    void 전체_쿼리_수가_상한을_넘으면_유형별_수와_함께_경고를_남긴다(CapturedOutput output) throws Exception {
        run("POST", "/orders/bulk", "/orders/bulk", () -> {
            for (int i = 0; i < 5; i++) {
                record(QueryType.SELECT, "select " + i, 1);
            }
            record(QueryType.INSERT, "insert into orders values (?)", 40);
            record(QueryType.UPDATE, "update orders set a=?", 4);
            record(QueryType.DELETE, "delete from orders where id=?", 2);
        });

        assertThat(output).contains(
                "query_count_high method=POST route=/orders/bulk total=51 select=5 insert=40 update=4 delete=2");
        assertThat(output).doesNotContain("query_n_plus_one");
    }

    @Test
    void 전체_쿼리_수가_상한과_같으면_경고하지_않는다(CapturedOutput output) throws Exception {
        run("POST", "/orders/bulk", "/orders/bulk", () -> record(QueryType.INSERT, "insert into orders values (?)", 50));

        assertThat(output).doesNotContain("query_count_high");
    }

    @Test
    void N_플러스_1_이면서_상한도_넘으면_경고는_한_줄만_남긴다(CapturedOutput output) throws Exception {
        run("GET", "/orders", "/orders", () -> record(QueryType.SELECT, ITEMS_SQL, 80));

        assertThat(output).contains("query_n_plus_one method=GET route=/orders total=80 repeat=80");
        assertThat(output).doesNotContain("query_count_high");
    }

    @Test
    void N_플러스_1_감지를_끄면_쿼리_수로만_판정한다(CapturedOutput output) throws Exception {
        properties.getNPlusOne().setEnabled(false);

        run("GET", "/orders", "/orders", () -> record(QueryType.SELECT, ITEMS_SQL, 80));

        assertThat(output).doesNotContain("query_n_plus_one");
        assertThat(output).contains("query_count_high method=GET route=/orders total=80 select=80 insert=0");
        assertThat(metrics.nPlusOne).isEmpty();
    }

    @Test
    void 로그의_sql_은_200자에서_자르고_줄바꿈과_따옴표를_정리한다(CapturedOutput output) throws Exception {
        String sql = "select  \"name\"\n\tfrom order_items\r\n where memo='" + "x".repeat(300) + "'";

        run("GET", "/orders", "/orders", () -> record(QueryType.SELECT, sql, 10));

        String expected = "select \\\"name\\\" from order_items where memo='";
        assertThat(output).contains("sql=\"" + expected + "x".repeat(200 - 43) + "\"");
        assertThat(Logfmt.sql(sql, 200)).doesNotContain("\n", "\r", "\t");
    }

    @Test
    void 경로_템플릿이_없는_요청은_route_가_대시다(CapturedOutput output) throws Exception {
        run("GET", "/unknown/123", null, () -> record(QueryType.SELECT, ITEMS_SQL, 10));

        assertThat(output).contains("query_n_plus_one method=GET route=- total=10");
        assertThat(output).doesNotContain("/unknown/123");
        assertThat(metrics.requests).containsExactly("GET - 10");
    }

    @Test
    void 표준이_아닌_HTTP_메서드는_OTHER_로_묶는다() throws Exception {
        run("HACK*/", "/orders", "/orders", () -> { });

        assertThat(metrics.requests).containsExactly("OTHER /orders 0");
    }

    @Test
    void 지표_기록에서_예외가_나도_요청은_실패하지_않는다() throws Exception {
        QueryObservabilityFilter broken = new QueryObservabilityFilter(properties, new QueryMetrics() {
            @Override
            public void recordRequest(String method, String route, int queries) {
                throw new IllegalStateException("registry closed");
            }
        });
        MockHttpServletResponse response = new MockHttpServletResponse();

        broken.doFilter(new MockHttpServletRequest("GET", "/orders"), response, (req, res) -> { });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(QueryContextHolder.current()).isNull();
    }

    private void run(String method, String uri, String route, ThrowingRunnable handler) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        FilterChain chain = (req, res) -> {
            if (route != null) {
                req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, route);
            }
            try {
                handler.run();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new ServletException(e);
            }
        };
        filter.doFilter(request, new MockHttpServletResponse(), chain);
    }

    private static void record(QueryType type, String sql, int times) {
        for (int i = 0; i < times; i++) {
            QueryContextHolder.current().record(type, sql);
        }
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static class RecordingMetrics implements QueryMetrics {

        private final List<String> requests = new ArrayList<>();
        private final List<String> nPlusOne = new ArrayList<>();

        @Override
        public void recordRequest(String method, String route, int queries) {
            requests.add(method + " " + route + " " + queries);
        }

        @Override
        public void recordNPlusOne(String method, String route) {
            nPlusOne.add(method + " " + route);
        }
    }
}
