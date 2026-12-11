package com.supportplatform.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderPaymentRepository extends JpaRepository<OrderPayment, UUID> {

    List<OrderPayment> findAllByOrderIdOrderBySubmittedAtDesc(UUID orderId);
}
