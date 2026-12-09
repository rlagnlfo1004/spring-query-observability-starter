package io.github.rlagnlfo1004.queryobservability.hibernate;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rlagnlfo1004.queryobservability.QueryObservabilityProperties.Comment.Position;
import io.github.rlagnlfo1004.queryobservability.context.QueryContext;
import io.github.rlagnlfo1004.queryobservability.context.QueryContextHolder;
import io.github.rlagnlfo1004.queryobservability.context.QueryType;
import io.github.rlagnlfo1004.queryobservability.metrics.QueryMetrics;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class QueryObservabilityStatementInspectorTest {

    private static final String SQL = "select o1_0.id from orders o1_0 where o1_0.id=?";

    private final QueryObservabilityStatementInspector inspector =
            new QueryObservabilityStatementInspector(true, Position.APPEND, QueryMetrics.NOOP);

    @AfterEach
    void 컨텍스트를_비운다() {
        QueryContextHolder.close();
    }

    @Test
    void 요청_안에서는_SQL_뒤에_주석을_붙인다() {
        QueryContextHolder.open(new QueryContext("GET", () -> "/orders/{id}"));

        assertThat(inspector.inspect(SQL)).isEqualTo(SQL + " /* GET /orders/[id] */");
    }

    @Test
    void position_이_prepend_면_앞에_붙인다() {
        QueryContextHolder.open(new QueryContext("GET", () -> "/orders/{id}"));
        var prepend = new QueryObservabilityStatementInspector(true, Position.PREPEND, QueryMetrics.NOOP);

        assertThat(prepend.inspect(SQL)).isEqualTo("/* GET /orders/[id] */ " + SQL);
    }

    @Test
    void 요청_컨텍스트가_없는_스레드의_SQL_은_그대로_돌려준다() {
        assertThat(inspector.inspect(SQL)).isSameAs(SQL);
    }

    @Test
    void 경로_템플릿이_아직_없으면_주석은_붙이지_않고_수만_센다() {
        QueryContext context = new QueryContext("GET", () -> null);
        QueryContextHolder.open(context);

        assertThat(inspector.inspect(SQL)).isSameAs(SQL);
        assertThat(context.total()).isEqualTo(1);
    }

    @Test
    void 주석을_꺼도_수는_센다() {
        QueryContext context = new QueryContext("GET", () -> "/orders/{id}");
        QueryContextHolder.open(context);
        var noComment = new QueryObservabilityStatementInspector(false, Position.APPEND, QueryMetrics.NOOP);

        assertThat(noComment.inspect(SQL)).isSameAs(SQL);
        assertThat(context.count(QueryType.SELECT)).isEqualTo(1);
    }

    @Test
    void 반복_횟수는_주석을_붙이기_전의_SQL_로_센다() {
        QueryContext context = new QueryContext("GET", () -> "/orders");
        QueryContextHolder.open(context);

        for (int i = 0; i < 3; i++) {
            inspector.inspect(SQL);
        }

        assertThat(context.maxRepeat()).isEqualTo(3);
        assertThat(context.maxRepeatSql()).isEqualTo(SQL);
    }

    @Test
    void 지표에는_요청_밖의_문장도_유형별로_기록한다() {
        List<QueryType> recorded = new ArrayList<>();
        var withMetrics = new QueryObservabilityStatementInspector(true, Position.APPEND, new QueryMetrics() {
            @Override
            public void recordStatement(QueryType type) {
                recorded.add(type);
            }
        });

        withMetrics.inspect(SQL);
        withMetrics.inspect("update orders set member_id=? where id=?");

        assertThat(recorded).containsExactly(QueryType.SELECT, QueryType.UPDATE);
    }

    @Test
    void 관측_코드에서_예외가_나면_삼키고_원래_SQL_을_돌려준다() {
        QueryContextHolder.open(new QueryContext("GET", () -> {
            throw new IllegalStateException("요청이 이미 재사용되었습니다");
        }));

        assertThat(inspector.inspect(SQL)).isSameAs(SQL);
    }

    @Test
    void 지표_기록에서_예외가_나도_원래_SQL_을_돌려준다() {
        var broken = new QueryObservabilityStatementInspector(true, Position.APPEND, new QueryMetrics() {
            @Override
            public void recordStatement(QueryType type) {
                throw new IllegalStateException("registry closed");
            }
        });

        assertThat(broken.inspect(SQL)).isSameAs(SQL);
    }

    @Test
    void null_은_null_로_돌려준다() {
        assertThat(inspector.inspect(null)).isNull();
    }
}
