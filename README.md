# spring-query-observability-starter

Hibernate StatementInspector 기반 쿼리 관측 스타터

JPA를 쓰는 Spring Boot 서버에 의존성 한 줄로 쿼리 추적 기능을 붙입니다.

## 제공할 기능

- SQL 출처 주석: 쿼리 뒤에 API 경로를 주석으로 붙여 DB slow log만 보고도 출처를 찾습니다
- 요청별 쿼리 수 집계와 N+1 경고
- readOnly 트랜잭션의 SET 쿼리를 줄이는 드라이버 기본 옵션
- 쿼리 지표를 Prometheus로 내보내기

## 사용 방법

```groovy
dependencies {
    implementation 'io.github.rlagnlfo1004:spring-query-observability-starter:0.0.1-SNAPSHOT'
}
```

```yaml
platform:
  query-observability:
    enabled: true   # false 면 자동 설정을 끈다
```

## 요구 사항

- Java 21
- Spring Boot 4.1

## 상태

초기 구성 단계입니다. 자동 설정 뼈대와 켜기·끄기 프로퍼티만 있습니다.
