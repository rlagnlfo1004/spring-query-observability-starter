package io.github.rlagnlfo1004.queryobservability.comment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SqlCommentSanitizerTest {

    @Test
    void 메서드와_경로_템플릿으로_주석을_만든다() {
        assertThat(SqlCommentSanitizer.comment("GET", "/orders")).isEqualTo("/* GET /orders */");
    }

    @Test
    void 경로_변수의_중괄호는_대괄호로_바꾼다() {
        assertThat(SqlCommentSanitizer.content("GET", "/orders/{id}")).isEqualTo("GET /orders/[id]");
        assertThat(SqlCommentSanitizer.content("GET", "/members/{memberId}/orders/{orderId}"))
                .isEqualTo("GET /members/[memberId]/orders/[orderId]");
    }

    @Test
    void JDBC_이스케이프_문법처럼_보이는_경로_변수도_중괄호가_남지_않는다() {
        assertThat(SqlCommentSanitizer.content("GET", "/reports/{date}")).isEqualTo("GET /reports/[date]");
        assertThat(SqlCommentSanitizer.content("GET", "/reports/{d '2026-01-01'}")).doesNotContain("{", "}", "'");
        assertThat(SqlCommentSanitizer.content("GET", "/reports/{fn now()}")).doesNotContain("{", "}", "(", ")");
    }

    @Test
    void 정규식이_붙은_경로_변수는_이름만_남긴다() {
        assertThat(SqlCommentSanitizer.content("GET", "/orders/{id:\\d+}")).isEqualTo("GET /orders/[id]");
        assertThat(SqlCommentSanitizer.content("GET", "/codes/{code:[a-z]{3}}/items")).isEqualTo("GET /codes/[code]/items");
    }

    @Test
    void 와일드카드_경로의_별표는_지운다() {
        assertThat(SqlCommentSanitizer.content("GET", "/files/**")).isEqualTo("GET /files/");
        assertThat(SqlCommentSanitizer.content("GET", "/files/{*path}")).isEqualTo("GET /files/[path]");
    }

    @Test
    void 주석을_닫고_SQL_을_이어_붙이려는_시도는_주석_안에_남는다() {
        String comment = SqlCommentSanitizer.comment("GET", "/orders */ ; drop table orders; /*");

        assertThat(comment).isEqualTo("/* GET /orders /  drop table orders / */");
        assertThat(inside(comment)).doesNotContain("*/", "/*", ";", "*");
    }

    @Test
    void 별표를_다른_문자_사이에_끼워_넣어도_주석을_닫을_수_없다() {
        // 허용하지 않는 문자를 지운 뒤에 '*' 와 '/' 가 붙어도 '*' 자체가 지워져 있어야 한다.
        String comment = SqlCommentSanitizer.comment("GET", "/a*?/b/?*c*\n/");

        assertThat(comment).isEqualTo("/* GET /a/b/c/ */");
        assertThat(inside(comment)).doesNotContain("*");
    }

    @Test
    void 물음표는_지운다() {
        // 주석 안의 ? 를 파라미터 자리로 세는 드라이버가 있다.
        assertThat(SqlCommentSanitizer.content("GET", "/orders?status=?")).isEqualTo("GET /ordersstatus");
    }

    @Test
    void 줄바꿈과_탭은_지운다() {
        assertThat(SqlCommentSanitizer.content("GET", "/orders\n-- x\r\n/items\t/1")).isEqualTo("GET /orders-- x/items/1");
    }

    @Test
    void 따옴표와_세미콜론과_역슬래시와_한글은_지운다() {
        assertThat(SqlCommentSanitizer.content("GET", "/o'r\"d`e;r\\s/주문#1")).isEqualTo("GET /orders/1");
    }

    @Test
    void 메서드도_정제한다() {
        assertThat(SqlCommentSanitizer.content("GET */ select", "/orders")).isEqualTo("GET / select /orders");
        assertThat(SqlCommentSanitizer.content(null, "/orders")).isEqualTo("/orders");
        assertThat(SqlCommentSanitizer.content("*", "/orders")).isEqualTo("/orders");
    }

    @Test
    void 길이는_상한에서_자른다() {
        String content = SqlCommentSanitizer.content("GET", "/" + "a".repeat(500));

        assertThat(content).hasSize(SqlCommentSanitizer.MAX_LENGTH).startsWith("GET /aaa");
    }

    @Test
    void 닫히지_않은_중괄호가_있어도_예외_없이_중괄호를_없앤다() {
        assertThat(SqlCommentSanitizer.content("GET", "/orders/{id")).isEqualTo("GET /orders/[id]");
        assertThat(SqlCommentSanitizer.content("GET", "/orders/id}")).isEqualTo("GET /orders/id");
        assertThat(SqlCommentSanitizer.content("GET", "/orders/{")).isEqualTo("GET /orders/[]");
    }

    @Test
    void 경로가_없거나_정제하고_남는_것이_없으면_null_이다() {
        assertThat(SqlCommentSanitizer.comment("GET", null)).isNull();
        assertThat(SqlCommentSanitizer.comment("GET", "")).isNull();
        assertThat(SqlCommentSanitizer.comment("GET", "***")).isNull();
        assertThat(SqlCommentSanitizer.comment("GET", " \n ")).isNull();
    }

    /** 주석을 여닫는 기호를 뺀 안쪽 내용. */
    private static String inside(String comment) {
        assertThat(comment).startsWith("/* ").endsWith(" */");
        return comment.substring(3, comment.length() - 3);
    }
}
