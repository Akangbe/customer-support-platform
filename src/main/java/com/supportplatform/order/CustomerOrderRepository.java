package com.supportplatform.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, UUID> {

    Optional<CustomerOrder> findByIdAndTenantId(UUID id, UUID tenantId);

    List<CustomerOrder> findAllByTenantIdAndConversationIdAndStatus(UUID tenantId, UUID conversationId, OrderStatus status);

    /** For the staff actions: two people confirming at once must not both win. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM CustomerOrder o WHERE o.id = :id AND o.tenantId = :tenantId")
    Optional<CustomerOrder> lockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @Query(value = "SELECT nextval('order_ref_seq')", nativeQuery = true)
    long nextRefNumber();

    /**
     * The queue. {@code search} matches the order ref, or the customer's phone
     * when {@code phoneDigits} is given; every filter is off when its
     * {@code any*} flag is true (null-typed enum parameters are not portable).
     */
    @Query(value = """
            SELECT o FROM CustomerOrder o, com.supportplatform.customer.Customer c
            WHERE c.id = o.customerId AND o.tenantId = :tenantId
              AND (:anyStatus = true OR o.status = :status)
              AND (:anyService = true OR o.service = :service)
              AND (:anySearch = true OR lower(o.ref) LIKE :refPattern OR (:phoneDigits <> '' AND c.phone LIKE :phonePattern))
            ORDER BY o.createdAt DESC
            """, countQuery = """
            SELECT count(o) FROM CustomerOrder o, com.supportplatform.customer.Customer c
            WHERE c.id = o.customerId AND o.tenantId = :tenantId
              AND (:anyStatus = true OR o.status = :status)
              AND (:anyService = true OR o.service = :service)
              AND (:anySearch = true OR lower(o.ref) LIKE :refPattern OR (:phoneDigits <> '' AND c.phone LIKE :phonePattern))
            """)
    Page<CustomerOrder> search(@Param("tenantId") UUID tenantId,
                               @Param("anyStatus") boolean anyStatus, @Param("status") OrderStatus status,
                               @Param("anyService") boolean anyService, @Param("service") ServiceCode service,
                               @Param("anySearch") boolean anySearch, @Param("refPattern") String refPattern,
                               @Param("phoneDigits") String phoneDigits, @Param("phonePattern") String phonePattern,
                               Pageable pageable);

    /** One statement, so it cannot overwrite a status change made to the same order at the same time. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE CustomerOrder o SET o.assignedUserId = null, o.updatedAt = :now
            WHERE o.tenantId = :tenantId AND o.assignedUserId = :userId AND o.status NOT IN :closed
            """)
    int unassignAllFrom(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId,
                        @Param("closed") Collection<OrderStatus> closed, @Param("now") Instant now);

    /** Counts per status for the same service and search filters, for the tabs. */
    @Query("""
            SELECT o.status, count(o) FROM CustomerOrder o, com.supportplatform.customer.Customer c
            WHERE c.id = o.customerId AND o.tenantId = :tenantId
              AND (:anyService = true OR o.service = :service)
              AND (:anySearch = true OR lower(o.ref) LIKE :refPattern OR (:phoneDigits <> '' AND c.phone LIKE :phonePattern))
            GROUP BY o.status
            """)
    List<Object[]> countByStatus(@Param("tenantId") UUID tenantId,
                                 @Param("anyService") boolean anyService, @Param("service") ServiceCode service,
                                 @Param("anySearch") boolean anySearch, @Param("refPattern") String refPattern,
                                 @Param("phoneDigits") String phoneDigits, @Param("phonePattern") String phonePattern);
}
