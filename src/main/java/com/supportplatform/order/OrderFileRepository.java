package com.supportplatform.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderFileRepository extends JpaRepository<OrderFile, UUID> {

    List<OrderFile> findAllByOrderId(UUID orderId);

    Optional<OrderFile> findByOrderIdAndKind(UUID orderId, OrderFileKind kind);
}
