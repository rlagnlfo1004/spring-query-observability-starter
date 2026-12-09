package io.github.rlagnlfo1004.queryobservability.web;

/** logfmt(key=value key2="공백 있는 값") 의 값을 만든다. Loki 에서 | logfmt 로 바로 파싱된다. */
final class Logfmt {

    private Logfmt() {
    }

    /** 공백·따옴표·등호가 있거나 비어 있으면 따옴표로 감싸고, 줄바꿈은 이스케이프해서 한 줄이 깨지지 않게 한다. */
    static String value(String raw) {
        boolean quote = raw.isEmpty();
        StringBuilder sb = new StringBuilder(raw.length() + 2);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '"' -> { sb.append("\\\""); quote = true; }
                case '\\' -> { sb.append("\\\\"); quote = true; }
                case '\n' -> { sb.append("\\n"); quote = true; }
                case '\r' -> { sb.append("\\r"); quote = true; }
                case '\t' -> { sb.append("\\t"); quote = true; }
                case ' ', '=' -> { sb.append(c); quote = true; }
                default -> sb.append(c);
            }
        }
        return quote ? '"' + sb.toString() + '"' : sb.toString();
    }

    /** SQL 을 로그 한 줄에 넣을 수 있게 줄인다. 연속한 공백과 줄바꿈은 공백 하나로 바꾸고, 상한에서 자른 뒤 따옴표로 감싼다. */
    static String sql(String sql, int maxLength) {
        StringBuilder sb = new StringBuilder(Math.min(sql.length(), maxLength));
        boolean space = false;
        for (int i = 0; i < sql.length() && sb.length() < maxLength; i++) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                space = sb.length() > 0;
                continue;
            }
            if (space) {
                sb.append(' ');
                space = false;
                if (sb.length() >= maxLength) {
                    break;
                }
            }
            sb.append(c);
        }
        String value = value(sb.toString());
        return value.startsWith("\"") ? value : '"' + value + '"';
    }
}
