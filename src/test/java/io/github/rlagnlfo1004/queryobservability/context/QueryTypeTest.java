package io.github.rlagnlfo1004.queryobservability.context;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QueryTypeTest {

    @Test
    void 첫_키워드로_유형을_판별한다() {
        assertThat(QueryType.of("select o1_0.id from orders o1_0 where o1_0.id=?")).isEqualTo(QueryType.SELECT);
        assertThat(QueryType.of("insert into orders (member_id,id) values (?,default)")).isEqualTo(QueryType.INSERT);
        assertThat(QueryType.of("update orders set member_id=? where id=?")).isEqualTo(QueryType.UPDATE);
        assertThat(QueryType.of("delete from orders where id=?")).isEqualTo(QueryType.DELETE);
    }

    @Test
    void 대소문자를_가리지_않는다() {
        assertThat(QueryType.of("SELECT 1")).isEqualTo(QueryType.SELECT);
        assertThat(QueryType.of("Update orders set a=1")).isEqualTo(QueryType.UPDATE);
    }

    @Test
    void 앞의_공백과_주석은_건너뛴다() {
        assertThat(QueryType.of("  \n\t select 1")).isEqualTo(QueryType.SELECT);
        assertThat(QueryType.of("/* GET /orders/[id] */ select 1")).isEqualTo(QueryType.SELECT);
        assertThat(QueryType.of("/* update */ /* insert */\n delete from orders")).isEqualTo(QueryType.DELETE);
        assertThat(QueryType.of("-- select\nupdate orders set a=1")).isEqualTo(QueryType.UPDATE);
    }

    @Test
    void 여는_괄호도_건너뛴다() {
        assertThat(QueryType.of("(select 1) union all (select 2)")).isEqualTo(QueryType.SELECT);
    }

    @Test
    void 뒤에_붙은_주석은_유형에_영향을_주지_않는다() {
        assertThat(QueryType.of("insert into orders values (?) /* DELETE /orders/[id] */")).isEqualTo(QueryType.INSERT);
    }

    @Test
    void 네_가지가_아니면_other_다() {
        assertThat(QueryType.of("with recent as (select 1) select * from recent")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("call next value for orders_seq")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("merge into orders using dual on (1=1)")).isEqualTo(QueryType.OTHER);
    }

    @Test
    void 키워드로_시작하는_다른_단어는_그_유형이_아니다() {
        assertThat(QueryType.of("selection")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("update_stats()")).isEqualTo(QueryType.OTHER);
    }

    @Test
    void 비어_있거나_주석뿐이거나_닫히지_않은_주석이면_other_다() {
        assertThat(QueryType.of(null)).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("   ")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("/* select */")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("/* select 1")).isEqualTo(QueryType.OTHER);
        assertThat(QueryType.of("-- select 1")).isEqualTo(QueryType.OTHER);
    }

    @Test
    void 태그는_소문자_이름이다() {
        assertThat(QueryType.SELECT.tag()).isEqualTo("select");
        assertThat(QueryType.OTHER.tag()).isEqualTo("other");
    }
}
