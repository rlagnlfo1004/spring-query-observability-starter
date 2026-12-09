package io.github.rlagnlfo1004.queryobservability.sample;

import io.github.rlagnlfo1004.queryobservability.sample.OrderService.OrderSummary;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

    private final OrderService orderService;
    private final JdbcTemplate jdbcTemplate;

    public OrderController(OrderService orderService, JdbcTemplate jdbcTemplate) {
        this.orderService = orderService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/orders/{id}")
    public OrderSummary order(@PathVariable("id") Long id) {
        return orderService.find(id);
    }

    @GetMapping("/orders")
    public List<OrderSummary> orders() {
        return orderService.findAllWithItemCount();
    }

    /** Hibernate 를 거치지 않고 JdbcTemplate 으로 직접 실행한다. */
    @GetMapping("/orders/count")
    public Long count() {
        return jdbcTemplate.queryForObject("select count(*) from orders where member_id > ?", Long.class, 0);
    }
}
