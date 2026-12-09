package io.github.rlagnlfo1004.queryobservability.sample;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sql.DataSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

/**
 * 테스트용 서비스의 인프라 빈. H2 인메모리 DB 를 쓰고, JDBC 로 실제로 넘어간 SQL 을 기록한다. Hibernate 의 인스펙터를 모두 거친
 * 최종 문자열을 보려면 Connection.prepareStatement 에 들어온 값을 봐야 하기 때문이다.
 */
@Configuration(proxyBeanMethods = false)
public class SampleInfrastructure {

    /** JDBC 드라이버에 넘어간 SQL. 스프링 컨텍스트가 여러 개여도 하나를 같이 쓰므로 테스트마다 비운다. */
    public static final List<String> JDBC_SQL = new CopyOnWriteArrayList<>();

    @Bean
    public DataSource dataSource() {
        DataSource h2 = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
        return new DelegatingDataSource(h2) {
            @Override
            public Connection getConnection() throws SQLException {
                return recording(super.getConnection());
            }
        };
    }

    @Bean
    public MeterRegistry meterRegistry() {
        return new SimpleMeterRegistry();
    }

    /** 요청 밖(애플리케이션 시작 스레드)에서 데이터를 넣는다. */
    @Bean
    public ApplicationRunner seedOrders(OrderService orderService) {
        return args -> orderService.seed();
    }

    private static Connection recording(Connection connection) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[] { Connection.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("prepareStatement") && args != null && args[0] instanceof String sql) {
                        JDBC_SQL.add(sql);
                    }
                    try {
                        return method.invoke(connection, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
