package io.github.rlagnlfo1004.queryobservability.context;

/** SQL 의 첫 키워드로 판별한 쿼리 유형. 지표의 type 태그와 로그 필드 이름으로 쓴다. */
public enum QueryType {

    SELECT("select"), INSERT("insert"), UPDATE("update"), DELETE("delete"), OTHER("other");

    private final String tag;

    QueryType(String tag) {
        this.tag = tag;
    }

    /** 지표 태그와 로그에 쓰는 소문자 이름. */
    public String tag() {
        return tag;
    }

    /**
     * 앞의 공백, 주석({@code /* ... *&#47;}, {@code -- ...}), 여는 괄호를 건너뛰고 첫 키워드를 본다. with 로 시작하는 CTE,
     * call, merge 처럼 네 가지에 들지 않는 문장은 OTHER 다. 문자열을 새로 만들지 않는다. 쿼리마다 불리기 때문이다.
     */
    public static QueryType of(String sql) {
        if (sql == null) {
            return OTHER;
        }
        int start = skipLeading(sql);
        if (matches(sql, start, "select")) {
            return SELECT;
        }
        if (matches(sql, start, "insert")) {
            return INSERT;
        }
        if (matches(sql, start, "update")) {
            return UPDATE;
        }
        if (matches(sql, start, "delete")) {
            return DELETE;
        }
        return OTHER;
    }

    private static int skipLeading(String sql) {
        int i = 0;
        int length = sql.length();
        while (i < length) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c) || c == '(') {
                i++;
            } else if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
                int end = sql.indexOf("*/", i + 2);
                if (end < 0) {
                    return length;
                }
                i = end + 2;
            } else if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
                int end = sql.indexOf('\n', i + 2);
                if (end < 0) {
                    return length;
                }
                i = end + 1;
            } else {
                break;
            }
        }
        return i;
    }

    /** 키워드가 그 자리에서 끝나야 한다. selection 같은 식별자를 select 로 보지 않기 위해서다. */
    private static boolean matches(String sql, int start, String keyword) {
        int end = start + keyword.length();
        if (!sql.regionMatches(true, start, keyword, 0, keyword.length())) {
            return false;
        }
        return end == sql.length() || !Character.isJavaIdentifierPart(sql.charAt(end));
    }
}
