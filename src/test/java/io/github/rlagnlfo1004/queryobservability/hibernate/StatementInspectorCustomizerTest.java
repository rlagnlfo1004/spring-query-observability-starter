package io.github.rlagnlfo1004.queryobservability.hibernate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;

class StatementInspectorCustomizerTest {

    private static final String KEY = "hibernate.session_factory.statement_inspector";

    /** 스타터의 인스펙터 자리에 넣는 가짜. 무엇을 받았는지 보이도록 뒤에 표시를 붙인다. */
    private final StatementInspector ours = sql -> sql + " /* ours */";
    private final StatementInspectorCustomizer customizer = new StatementInspectorCustomizer(ours);
    private final Map<String, Object> properties = new HashMap<>();

    @Test
    void 키는_Hibernate_의_상수와_같다() {
        assertThat(StatementInspectorCustomizer.STATEMENT_INSPECTOR)
                .isEqualTo(org.hibernate.cfg.JdbcSettings.STATEMENT_INSPECTOR)
                .isEqualTo(KEY);
    }

    @Test
    void 기존_값이_없으면_스타터의_인스펙터를_넣는다() {
        customizer.customize(properties);

        assertThat(properties.get(KEY)).isSameAs(ours);
    }

    @Test
    void 기존_값이_인스턴스면_먼저_실행하고_그_결과에_이어_붙인다() {
        StatementInspector existing = sql -> sql.replace("orders", "orders_v2");
        properties.put(KEY, existing);

        customizer.customize(properties);

        assertThat(inspect("select * from orders")).isEqualTo("select * from orders_v2 /* ours */");
    }

    @Test
    void 기존_값이_Class_여도_이어_붙인다() {
        properties.put(KEY, UpperCaseInspector.class);

        customizer.customize(properties);

        assertThat(inspect("select 1")).isEqualTo("SELECT 1 /* ours */");
    }

    @Test
    void 기존_값이_클래스_이름_문자열이어도_이어_붙인다() {
        properties.put(KEY, UpperCaseInspector.class.getName());

        customizer.customize(properties);

        assertThat(inspect("select 1")).isEqualTo("SELECT 1 /* ours */");
    }

    @Test
    void 기존_인스펙터가_null_을_돌려주면_원래_SQL_에_이어_붙인다() {
        properties.put(KEY, (StatementInspector) sql -> null);

        customizer.customize(properties);

        assertThat(inspect("select 1")).isEqualTo("select 1 /* ours */");
    }

    @Test
    void 기존_인스펙터의_예외는_삼키지_않는다() {
        properties.put(KEY, (StatementInspector) sql -> {
            throw new IllegalStateException("서비스의 규칙 위반");
        });

        customizer.customize(properties);

        assertThatThrownBy(() -> inspect("select 1")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 기존_값을_인스펙터로_만들_수_없으면_그대로_둔다() {
        properties.put(KEY, "com.example.NoSuchInspector");
        customizer.customize(properties);
        assertThat(properties.get(KEY)).isEqualTo("com.example.NoSuchInspector");

        properties.put(KEY, String.class);
        customizer.customize(properties);
        assertThat(properties.get(KEY)).isEqualTo(String.class);
    }

    @Test
    void 두_번_실행해도_한_번만_붙는다() {
        properties.put(KEY, new UpperCaseInspector());

        customizer.customize(properties);
        customizer.customize(properties);

        assertThat(inspect("select 1")).isEqualTo("SELECT 1 /* ours */");

        Map<String, Object> empty = new HashMap<>();
        customizer.customize(empty);
        customizer.customize(empty);
        assertThat(empty.get(KEY)).isSameAs(ours);
    }

    @Test
    void 다른_커스터마이저보다_뒤에_실행되도록_순서가_가장_낮다() {
        assertThat(customizer.getOrder()).isEqualTo(Ordered.LOWEST_PRECEDENCE);
    }

    private String inspect(String sql) {
        return ((StatementInspector) properties.get(KEY)).inspect(sql);
    }

    public static class UpperCaseInspector implements StatementInspector {

        @Override
        public String inspect(String sql) {
            return sql.toUpperCase();
        }
    }
}
