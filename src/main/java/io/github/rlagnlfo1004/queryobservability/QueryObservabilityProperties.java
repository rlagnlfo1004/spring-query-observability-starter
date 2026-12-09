package io.github.rlagnlfo1004.queryobservability;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platform.query-observability")
public class QueryObservabilityProperties {

    /** 이 스타터의 자동 설정을 켤지 정한다. */
    private boolean enabled = true;

    /** 한 요청의 전체 쿼리 수가 이 값을 넘으면 query_count_high 경고를 남긴다. */
    private int maxQueriesPerRequest = 50;

    /** 이 접두사로 시작하는 경로는 쿼리를 세지 않고 주석도 붙이지 않는다. */
    private List<String> excludePrefixes = new ArrayList<>(List.of("/swagger-ui", "/v3/api-docs", "/actuator"));

    private final Comment comment = new Comment();
    private final NPlusOne nPlusOne = new NPlusOne();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxQueriesPerRequest() {
        return maxQueriesPerRequest;
    }

    /** 0 이하면 모든 요청이 경고 대상이 된다. 설정 실수이므로 시작할 때 실패시킨다. */
    public void setMaxQueriesPerRequest(int maxQueriesPerRequest) {
        if (maxQueriesPerRequest < 1) {
            throw new IllegalArgumentException(
                    "platform.query-observability.max-queries-per-request 는 1 이상이어야 합니다: " + maxQueriesPerRequest);
        }
        this.maxQueriesPerRequest = maxQueriesPerRequest;
    }

    public List<String> getExcludePrefixes() {
        return excludePrefixes;
    }

    public void setExcludePrefixes(List<String> excludePrefixes) {
        this.excludePrefixes = excludePrefixes == null ? new ArrayList<>() : excludePrefixes;
    }

    public Comment getComment() {
        return comment;
    }

    public NPlusOne getNPlusOne() {
        return nPlusOne;
    }

    public static class Comment {

        /** SQL 에 출처 주석(HTTP 메서드와 경로 템플릿)을 붙일지 정한다. */
        private boolean enabled = true;

        /**
         * 주석을 붙이는 위치. 기본은 SQL 뒤다. SQL 의 앞부분은 쿼리 유형을 판별하는 데 쓰이고, ^SELECT 정규식으로 라우팅하는
         * 프록시(ProxySQL 등)가 있기 때문이다.
         */
        private Position position = Position.APPEND;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public Position getPosition() {
            return position;
        }

        public void setPosition(Position position) {
            if (position == null) {
                throw new IllegalArgumentException(
                        "platform.query-observability.comment.position 은 append 또는 prepend 여야 합니다");
            }
            this.position = position;
        }

        public enum Position {
            /** SQL 뒤에 붙인다: select ... /* GET /orders/[id] *&#47; */
            APPEND,
            /** SQL 앞에 붙인다: /* GET /orders/[id] *&#47; select ... */
            PREPEND
        }
    }

    public static class NPlusOne {

        /** 같은 SELECT 가 한 요청에서 반복되면 query_n_plus_one 경고를 남길지 정한다. */
        private boolean enabled = true;

        /** 같은 SELECT 가 한 요청에서 이 횟수 이상 실행되면 N+1 로 본다. */
        private int threshold = 10;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getThreshold() {
            return threshold;
        }

        /** 1 이하면 SELECT 를 한 번만 실행한 요청도 N+1 이 된다. 설정 실수이므로 시작할 때 실패시킨다. */
        public void setThreshold(int threshold) {
            if (threshold < 2) {
                throw new IllegalArgumentException(
                        "platform.query-observability.n-plus-one.threshold 는 2 이상이어야 합니다: " + threshold);
            }
            this.threshold = threshold;
        }
    }
}
