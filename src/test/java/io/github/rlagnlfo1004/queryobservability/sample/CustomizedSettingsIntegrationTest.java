package io.github.rlagnlfo1004.queryobservability.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 기본값을 바꾼 서비스. 기존 StatementInspector 를 클래스 이름으로(spring.jpa.properties) 등록했고, 주석 위치를 앞으로 옮겼으며,
 * 쿼리 수 상한을 낮추고 N+1 감지를 껐다.
 */
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector="
                + "io.github.rlagnlfo1004.queryobservability.sample.CustomizedSettingsIntegrationTest$HintInspector",
        "platform.query-observability.comment.position=prepend",
        "platform.query-observability.n-plus-one.enabled=false",
        "platform.query-observability.max-queries-per-request=5" })
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class CustomizedSettingsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void 기록을_비운다() {
        SampleInfrastructure.JDBC_SQL.clear();
    }

    @Test
    void 클래스_이름으로_등록한_기존_인스펙터의_결과에_주석을_앞에_붙인다() throws Exception {
        mockMvc.perform(get("/orders/3")).andExpect(status().isOk());

        assertThat(SampleInfrastructure.JDBC_SQL).containsExactly(
                "/* GET /orders/[id] */ select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=? -- svc");
    }

    @Test
    void N_플러스_1_감지를_끄면_쿼리_수_상한으로_경고한다(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/orders")).andExpect(status().isOk());

        assertThat(output).contains(
                "query_count_high method=GET route=/orders total=13 select=13 insert=0 update=0 delete=0");
        assertThat(output).doesNotContain("query_n_plus_one");
    }

    /** 서비스가 쓰던 인스펙터. SQL 뒤에 표시를 붙여서, 스타터가 이 결과를 이어받았는지 보이게 한다. */
    public static class HintInspector implements StatementInspector {

        @Override
        public String inspect(String sql) {
            return sql + " -- svc";
        }
    }
}
