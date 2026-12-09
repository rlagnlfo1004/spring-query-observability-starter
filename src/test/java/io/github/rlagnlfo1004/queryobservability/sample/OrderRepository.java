package io.github.rlagnlfo1004.queryobservability.sample;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {
}
