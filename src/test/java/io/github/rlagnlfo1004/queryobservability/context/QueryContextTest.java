package io.github.rlagnlfo1004.queryobservability.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class QueryContextTest {

    @AfterEach
    void 컨텍스트를_비운다() {
        QueryContextHolder.close();
    }

    @Test
    void 전체_수와_유형별_수를_센다() {
        QueryContext context = new QueryContext("GET", () -> "/orders");

        context.record(QueryType.SELECT, "select 1");
        context.record(QueryType.SELECT, "select 2");
        context.record(QueryType.INSERT, "insert into a values (?)");
        context.record(QueryType.UPDATE, "update a set b=?");
        context.record(QueryType.DELETE, "delete from a");
        context.record(QueryType.OTHER, "call next value for seq");

        assertThat(context.total()).isEqualTo(6);
        assertThat(context.count(QueryType.SELECT)).isEqualTo(2);
        assertThat(context.count(QueryType.INSERT)).isEqualTo(1);
        assertThat(context.count(QueryType.UPDATE)).isEqualTo(1);
        assertThat(context.count(QueryType.DELETE)).isEqualTo(1);
        assertThat(context.count(QueryType.OTHER)).isEqualTo(1);
    }

    @Test
    void 같은_SELECT_가_반복된_횟수와_그_문장을_기억한다() {
        QueryContext context = new QueryContext("GET", () -> "/orders");

        context.record(QueryType.SELECT, "select * from orders");
        for (int i = 0; i < 5; i++) {
            context.record(QueryType.SELECT, "select * from order_items where order_id=?");
        }
        context.record(QueryType.SELECT, "select * from members where id=?");

        assertThat(context.maxRepeat()).isEqualTo(5);
        assertThat(context.maxRepeatSql()).isEqualTo("select * from order_items where order_id=?");
        assertThat(context.trackedStatements()).isEqualTo(3);
    }

    @Test
    void SELECT_가_아닌_문장은_반복으로_세지_않는다() {
        QueryContext context = new QueryContext("POST", () -> "/orders");

        for (int i = 0; i < 30; i++) {
            context.record(QueryType.INSERT, "insert into order_items (name) values (?)");
        }

        assertThat(context.total()).isEqualTo(30);
        assertThat(context.maxRepeat()).isZero();
        assertThat(context.maxRepeatSql()).isNull();
        assertThat(context.trackedStatements()).isZero();
    }

    @Test
    void 서로_다른_문장이_상한에_닿으면_새_문장은_추적하지_않는다() {
        QueryContext context = new QueryContext("GET", () -> "/orders", 3);

        for (int i = 0; i < 10; i++) {
            context.record(QueryType.SELECT, "select " + i);
        }

        assertThat(context.trackedStatements()).isEqualTo(3);
        assertThat(context.total()).isEqualTo(10);
        assertThat(context.count(QueryType.SELECT)).isEqualTo(10);
    }

    @Test
    void 상한에_닿은_뒤에도_이미_추적하던_문장은_계속_센다() {
        QueryContext context = new QueryContext("GET", () -> "/orders", 2);
        context.record(QueryType.SELECT, "select a");
        context.record(QueryType.SELECT, "select b");

        for (int i = 0; i < 20; i++) {
            context.record(QueryType.SELECT, "select untracked");
        }
        for (int i = 0; i < 4; i++) {
            context.record(QueryType.SELECT, "select b");
        }

        assertThat(context.maxRepeat()).isEqualTo(5);
        assertThat(context.maxRepeatSql()).isEqualTo("select b");
        assertThat(context.trackedStatements()).isEqualTo(2);
    }

    @Test
    void 기본_상한은_200_개다() {
        QueryContext context = new QueryContext("GET", () -> "/orders");

        for (int i = 0; i < 1000; i++) {
            context.record(QueryType.SELECT, "select " + i);
        }

        assertThat(context.trackedStatements()).isEqualTo(200);
        assertThat(context.total()).isEqualTo(1000);
    }

    @Test
    void 경로_템플릿이_아직_없으면_주석도_없다가_정해지면_생긴다() {
        AtomicReference<String> route = new AtomicReference<>();
        QueryContext context = new QueryContext("GET", route::get);

        assertThat(context.comment()).isNull();

        route.set("/orders/{id}");
        assertThat(context.comment()).isEqualTo("/* GET /orders/[id] */");
    }

    @Test
    void 주석은_경로가_같으면_한_번만_만든다() {
        AtomicInteger reads = new AtomicInteger();
        QueryContext context = new QueryContext("GET", () -> {
            reads.incrementAndGet();
            return "/orders/{id}";
        });

        String first = context.comment();
        String second = context.comment();

        assertThat(second).isSameAs(first);
        assertThat(reads).hasValue(2);
    }

    @Test
    void 홀더는_열고_닫은_스레드에서만_보인다() throws InterruptedException {
        QueryContext context = new QueryContext("GET", () -> "/orders");
        QueryContextHolder.open(context);
        AtomicReference<QueryContext> seenByOtherThread = new AtomicReference<>(context);

        Thread thread = new Thread(() -> seenByOtherThread.set(QueryContextHolder.current()));
        thread.start();
        thread.join();

        assertThat(QueryContextHolder.current()).isSameAs(context);
        assertThat(seenByOtherThread.get()).isNull();
        assertThat(QueryContextHolder.close()).isSameAs(context);
        assertThat(QueryContextHolder.current()).isNull();
    }
}
