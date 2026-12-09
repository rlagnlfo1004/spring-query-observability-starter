package io.github.rlagnlfo1004.queryobservability.sample;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    /** 테스트가 시작할 때 넣어 두는 주문 수. N+1 기준(10)보다 많다. */
    public static final int ORDER_COUNT = 12;

    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public void seed() {
        for (int i = 1; i <= ORDER_COUNT; i++) {
            Order order = new Order((long) i);
            order.addItem("item-" + i + "-a");
            order.addItem("item-" + i + "-b");
            orders.save(order);
        }
    }

    @Transactional(readOnly = true)
    public OrderSummary find(Long id) {
        Order order = orders.findById(id).orElseThrow();
        return new OrderSummary(order.getId(), order.getMemberId(), -1);
    }

    /** 주문마다 항목을 지연 로딩한다. 주문 목록 쿼리 1번에 항목 쿼리가 주문 수만큼 따라붙는 N+1 이다. */
    @Transactional(readOnly = true)
    public List<OrderSummary> findAllWithItemCount() {
        return orders.findAll().stream()
                .map(order -> new OrderSummary(order.getId(), order.getMemberId(), order.getItems().size()))
                .toList();
    }

    public record OrderSummary(Long id, Long memberId, int itemCount) {
    }
}
