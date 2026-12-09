package io.github.rlagnlfo1004.queryobservability.comment;

/**
 * SQL 주석에 넣을 값을 정제한다. 주석에 들어가는 값은 경로 템플릿이라서 개발자가 쓴 문자열이지만, 그대로 믿지 않고 허용한 문자만
 * 남긴다. 이 클래스를 거친 값으로는 주석을 닫거나({@code *&#47;}) 새로 열 수 없고, JDBC 드라이버가 해석하는 문자도 남지 않는다.
 *
 * 1. 경로 변수 {@code {id}} 는 {@code [id]} 로 바꾼다. 중괄호는 JDBC 이스케이프 문법({@code {d ...}}, {@code {fn ...}})과
 *    겹친다. 정규식이 붙은 변수 {@code {id:\d+}} 는 이름만 남긴다.
 * 2. 영문자, 숫자, {@code / _ . - [ ]}, 공백만 남기고 나머지는 지운다. 별표를 허용하지 않으므로 {@code *&#47;} 와
 *    {@code /*} 가 만들어질 수 없다. 물음표(JDBC 파라미터 자리), 따옴표, 세미콜론, 줄바꿈도 여기서 지워진다.
 * 3. 길이를 상한에서 자른다.
 */
public final class SqlCommentSanitizer {

    /** 주석 내용(메서드 + 공백 + 경로)의 길이 상한. */
    public static final int MAX_LENGTH = 120;

    private SqlCommentSanitizer() {
    }

    /**
     * 주석 안에 넣을 내용을 만든다. 예: {@code GET /orders/[id]}. 정제하고 나서 남는 것이 없으면 null 을 돌려준다.
     *
     * @param method HTTP 메서드
     * @param route 경로 템플릿. 실제 URI 를 넘기면 안 된다.
     */
    public static String content(String method, String route) {
        if (route == null) {
            return null;
        }
        String path = sanitize(replacePathVariables(route));
        if (path.isEmpty()) {
            return null;
        }
        String verb = method == null ? "" : sanitize(method);
        String content = verb.isEmpty() ? path : verb + ' ' + path;
        return content.length() > MAX_LENGTH ? content.substring(0, MAX_LENGTH).stripTrailing() : content;
    }

    /** SQL 에 붙일 수 있는 주석 전체를 만든다. 예: {@code /* GET /orders/[id] *&#47;}. 내용이 없으면 null 이다. */
    public static String comment(String method, String route) {
        String content = content(method, route);
        return content == null ? null : "/* " + content + " */";
    }

    /** {@code {name}}, {@code {name:regex}}, {@code {*name}} 을 {@code [name]} 으로 바꾼다. 정규식 안의 중괄호도 짝을 맞춰 건너뛴다. */
    static String replacePathVariables(String route) {
        StringBuilder sb = new StringBuilder(route.length());
        int i = 0;
        while (i < route.length()) {
            char c = route.charAt(i);
            if (c != '{') {
                sb.append(c);
                i++;
                continue;
            }
            int depth = 1;
            int j = i + 1;
            int nameEnd = -1;
            while (j < route.length() && depth > 0) {
                char d = route.charAt(j);
                if (d == '{') {
                    depth++;
                } else if (d == '}') {
                    depth--;
                } else if (d == ':' && nameEnd < 0 && depth == 1) {
                    nameEnd = j;
                }
                j++;
            }
            // 닫는 중괄호가 없으면 j 는 문자열 끝이다. 남은 부분을 변수 이름으로 다루고, 허용하지 않는 문자는 뒤에서 지워진다.
            int close = depth == 0 ? j - 1 : j;
            sb.append('[').append(route, i + 1, nameEnd >= 0 ? nameEnd : close).append(']');
            i = j;
        }
        return sb.toString();
    }

    /** 허용한 문자만 남긴다. 공백이 아닌 공백 문자(줄바꿈, 탭)는 지운다. */
    static String sanitize(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (allowed(c)) {
                sb.append(c);
            }
        }
        return sb.toString().strip();
    }

    private static boolean allowed(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '/' || c == '_' || c == '.' || c == '-' || c == '[' || c == ']' || c == ' ';
    }
}
