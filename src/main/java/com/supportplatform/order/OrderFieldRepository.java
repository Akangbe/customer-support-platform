package com.supportplatform.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderFieldRepository extends JpaRepository<OrderField, UUID> {

    List<OrderField> findAllByOrderIdOrderBySortOrderAsc(UUID orderId);

    Optional<OrderField> findByOrderIdAndKey(UUID orderId, String key);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM OrderField f WHERE f.orderId = :orderId AND f.key = :key")
    void deleteAnswer(@Param("orderId") UUID orderId, @Param("key") String key);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM OrderField f WHERE f.orderId = :orderId")
    void deleteAllForOrder(@Param("orderId") UUID orderId);
}
