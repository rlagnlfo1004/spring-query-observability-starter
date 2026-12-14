# spring-query-observability-starter

SQL 출처 주석 · 요청별 쿼리 수 · N+1 경고 스타터

JPA(Hibernate)를 쓰는 Spring Boot 서버에 의존성 한 줄만 추가하면, 실행되는 SQL 뒤에 그 쿼리를 보낸 API가 주석으로 붙고, 요청 하나가 쿼리를 몇 번 실행했는지 세어서 N+1이 의심되면 경고 로그를 남깁니다. 서비스 코드는 고치지 않습니다.

## 제공하는 기능

| 기능 | 하는 일 |
| --- | --- |
| SQL 출처 주석 | SQL 뒤에 HTTP 메서드와 경로 템플릿을 주석으로 붙입니다: `select ... where o1_0.id=? /* GET /orders/[id] */` |
| 요청별 쿼리 수 | 요청 하나에서 Hibernate가 준비한 SQL을 전체 수와 유형별 수(select, insert, update, delete, other)로 셉니다 |
| N+1 경고 | 같은 SELECT 문장이 한 요청에서 10번 이상 반복되면 `query_n_plus_one` WARN 한 줄을 남깁니다 |
| 쿼리 수 경고 | N+1이 아니어도 한 요청의 쿼리가 50개를 넘으면 `query_count_high` WARN 한 줄을 남깁니다 |
| 지표 | `MeterRegistry` 빈이 있으면 문장 수, 요청별 쿼리 수 분포, N+1 횟수를 Micrometer 지표로 내보냅니다 |
| 기존 설정 보존 | 서비스가 이미 등록한 `StatementInspector`를 덮어쓰지 않고, 그 결과에 이어서 실행합니다 |

## 사용 방법

```groovy
dependencies {
    implementation 'io.github.rlagnlfo1004:spring-query-observability-starter:0.0.1-SNAPSHOT'
}
```

의존성만 추가하면 기본값으로 켜집니다. 기본값을 바꿀 때만 설정을 씁니다.

```yaml
platform:
  query-observability:
    enabled: true                      # false면 스타터 전체를 끕니다
    comment:
      enabled: true                    # SQL에 출처 주석을 붙입니다
      position: append                 # append: SQL 뒤, prepend: SQL 앞
    n-plus-one:
      enabled: true
      threshold: 10                    # 같은 SELECT가 이 횟수 이상 반복되면 경고합니다 (2 이상)
    max-queries-per-request: 50        # 전체 쿼리 수가 이 값을 넘으면 경고합니다 (1 이상)
    exclude-prefixes: [/swagger-ui, /v3/api-docs, /actuator]
```

- `threshold`가 1 이하이거나, `max-queries-per-request`가 0 이하이거나, `position`이 `append`와 `prepend`가 아니면 애플리케이션이 시작할 때 실패합니다.
- 스타터를 빼거나 `enabled: false`로 두면 넣기 전과 똑같이 동작합니다.

### SQL 출처 주석

아래는 테스트에서 H2 JDBC 드라이버로 실제로 넘어간 SQL입니다. 컨트롤러의 매핑은 `@GetMapping("/orders/{id}")`이고 요청은 `GET /orders/3`입니다.

```sql
select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=? /* GET /orders/[id] */
```

- 주석은 SQL **뒤에** 붙입니다. SQL의 앞부분은 쿼리 유형(SELECT, UPDATE 등)을 판별하는 데 쓰이고, ProxySQL처럼 `^SELECT` 정규식으로 읽기와 쓰기를 나누는 프록시가 있기 때문입니다. 앞에 붙여야 하면 `comment.position: prepend`로 바꿉니다.
- 주석에는 실제 URI(`/orders/3`)가 아니라 경로 템플릿을 넣습니다. 실제 URI를 넣으면 요청마다 SQL 문자열이 달라져서 드라이버와 DB의 문장 캐시를 쓸 수 없게 되고, 사용자가 입력한 값이 SQL에 들어가기 때문입니다.
- 경로 변수의 중괄호는 대괄호로 바꿉니다(`{id}`는 `[id]`가 됩니다). 중괄호는 JDBC 이스케이프 문법(`{d ...}`, `{fn ...}`)과 겹칩니다. 정규식이 붙은 변수 `{id:\d+}`는 이름만 남겨 `[id]`가 됩니다.
- 주석 내용에는 영문자, 숫자, `/ _ . - [ ]`, 공백만 남기고 나머지는 지웁니다. 별표를 허용하지 않으므로 주석을 닫는 `*/`를 만들 수 없습니다. 물음표, 따옴표, 세미콜론, 줄바꿈도 지워집니다. 길이는 120자에서 자릅니다.
- HTTP 메서드가 표준 메서드(GET, POST, PUT, PATCH, DELETE, HEAD, OPTIONS, TRACE)가 아니면 `OTHER`로 적습니다.

### 경고 로그

아래 두 줄은 테스트에서 실제로 출력된 로그입니다. 주문 12건을 조회한 뒤 주문마다 항목을 지연 로딩하는 `GET /orders` 요청입니다.

```
query_n_plus_one method=GET route=/orders total=13 repeat=12 sql="select i1_0.order_id,i1_0.id,i1_0.name from order_items i1_0 where i1_0.order_id=?"
query_count_high method=GET route=/orders total=13 select=13 insert=0 update=0 delete=0
```

- `query_n_plus_one`의 `total`은 요청의 전체 쿼리 수이고, `repeat`은 가장 많이 반복된 SELECT의 실행 횟수이며, `sql`은 그 문장입니다. `sql`은 200자에서 자르고 줄바꿈과 연속한 공백은 공백 하나로 바꿉니다.
- `query_count_high`는 N+1 감지를 끄고(`n-plus-one.enabled: false`) 상한을 5로 낮춘 설정에서 나온 줄입니다. 기본 설정에서는 전체 쿼리 수가 50을 넘을 때 남습니다.
- 경고는 한 요청에 한 줄만 남깁니다. N+1이면서 쿼리 수 상한도 넘은 요청은 `query_n_plus_one`만 남깁니다.
- Hibernate가 만든 SQL은 값이 `?`로 들어가므로, 문자열이 같으면 같은 문장으로 봅니다.
- 로거 이름은 `io.github.rlagnlfo1004.queryobservability.query`입니다.
- `spring-request-logging-starter`를 함께 쓰면 이 로그 줄에도 MDC의 `traceId`가 붙습니다. 이 스타터의 필터가 로깅 스타터의 필터 바로 안쪽에서 실행되기 때문입니다.

### 지표

`MeterRegistry` 빈이 있을 때만 등록합니다. Micrometer가 없는 서비스에서는 지표 없이 나머지 기능만 동작합니다.

| 지표 | 종류 | 태그 | 의미 |
| --- | --- | --- | --- |
| `query.observability.statements` | Counter | `type` (select, insert, update, delete, other) | Hibernate가 준비한 SQL 문장 수입니다. 요청 밖 스레드의 문장도 포함합니다 |
| `query.observability.queries.per.request` | DistributionSummary | `method`, `route` | 요청 하나가 실행한 쿼리 수입니다 |
| `query.observability.n.plus.one` | Counter | `method`, `route` | N+1이 감지된 요청 수입니다 |

- Prometheus에서는 `query_observability_statements_total`, `query_observability_queries_per_request`, `query_observability_n_plus_one_total`로 보입니다.
- `route` 태그에는 경로 템플릿(`/orders/{id}`)만 넣고, 경로 템플릿이 없으면 `-`를 넣습니다. 실제 URI와 SQL은 태그에 넣지 않습니다.
- 서비스가 `QueryMetrics` 빈을 직접 등록하면 스타터의 구현은 물러납니다.

### 이미 StatementInspector를 쓰는 서비스

Hibernate는 `hibernate.session_factory.statement_inspector`에 인스펙터를 하나만 받습니다. 서비스가 이 키에 값을 이미 넣었으면(인스턴스, `Class`, 클래스 이름 문자열 모두 가능합니다) 스타터는 덮어쓰지 않고, 기존 인스펙터를 먼저 실행한 뒤 그 결과에 주석을 붙입니다.

```
서비스의 인스펙터가 본 SQL:  select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=?
JDBC로 넘어간 SQL:           select o1_0.id,o1_0.member_id from orders o1_0 where o1_0.id=? /* GET /orders/[id] */
```

- 기존 인스펙터가 던진 예외는 스타터가 삼키지 않습니다. 스타터를 넣기 전과 같은 동작입니다.
- 기존 값을 인스펙터로 만들 수 없으면(클래스를 찾지 못하는 경우 등) 그 값을 그대로 두고 WARN 로그를 남기며, 스타터의 인스펙터는 붙이지 않습니다.

## 자동으로 적용되지 않는 경우와 한계

- **실행 시간은 재지 않습니다.** `StatementInspector`는 SQL을 실행할 때가 아니라 준비할 때 불립니다. 그래서 쿼리 수는 셀 수 있지만 실행 시간은 알 수 없고, 실행 시간 지표도 만들지 않았습니다. 느린 쿼리는 DB의 slow log에서 찾고, 그 SQL에 붙은 주석으로 어느 API의 쿼리인지 확인합니다.
- **요청 밖 스레드의 SQL은 그대로 통과합니다.** 스케줄러, `@Async`, 애플리케이션 시작 시점의 쿼리에는 주석을 붙이지 않고 요청별 쿼리 수에도 넣지 않습니다. `query.observability.statements` 카운터에만 들어갑니다.
- **Hibernate를 거치지 않는 쿼리는 대상이 아닙니다.** `JdbcTemplate`이나 MyBatis로 직접 실행한 SQL은 `StatementInspector`를 지나지 않으므로 주석이 붙지 않고 수에도 들어가지 않습니다.
- **핸들러 매핑 전에 실행된 쿼리에는 주석이 없습니다.** 경로 템플릿은 핸들러 매핑이 끝나야 정해집니다. 시큐리티 필터처럼 그보다 먼저 실행되는 코드가 보낸 쿼리는 수에는 들어가지만 주석은 붙지 않습니다.
- **컨트롤러에 매핑되지 않은 경로는 `route`가 `/**`입니다.** 스프링 MVC의 정적 리소스 핸들러가 그 요청을 받기 때문입니다.
- **서로 다른 SELECT 문장은 요청당 200개까지만 반복 횟수를 추적합니다.** 요청이 커져도 메모리가 계속 늘지 않게 하기 위한 상한입니다. 상한을 넘은 뒤에 처음 나온 문장은 전체 수에는 들어가지만 N+1 판정에서는 빠집니다.
- **스프링 부트의 Hibernate 자동 구성을 쓰지 않는 서비스에는 인스펙터가 등록되지 않습니다.** 스타터는 `HibernatePropertiesCustomizer`로 등록하는데, 이 커스터마이저는 스프링 부트가 `EntityManagerFactory`를 만들 때만 실행됩니다. `EntityManagerFactory`를 직접 구성하는 서비스는 `QueryObservabilityStatementInspector` 빈을 주입받아 `hibernate.session_factory.statement_inspector`에 넣습니다.
- `exclude-prefixes`로 시작하는 경로의 요청은 쿼리를 세지 않고 주석도 붙이지 않습니다.
- 서블릿 웹 애플리케이션이 아니면 필터를 만들지 않으므로 주석과 경고가 없고, 문장 수 카운터만 동작합니다. Hibernate가 클래스패스에 없으면 아무 빈도 등록하지 않습니다.

## 요구 사항

- Java 17 이상
- Spring Boot 3.4 이상의 3.x, 또는 Spring Boot 4.x
- `spring-boot-starter-data-jpa` (Spring Boot 3은 Hibernate 6, Spring Boot 4는 Hibernate 7)

Spring Boot 3과 4는 `HibernatePropertiesCustomizer`의 패키지가 다릅니다. 스타터 jar에는 두 버전용 자동 구성이 모두 들어 있고, 서비스의 Spring Boot 버전에 맞는 쪽만 켜집니다. 빌드할 때 Spring Boot 3.4.4와 4.1.0으로 각각 테스트합니다(`./gradlew test boot3Test`).
