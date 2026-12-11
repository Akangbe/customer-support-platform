package com.supportplatform.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServicePriceRepository extends JpaRepository<ServicePrice, UUID> {

    List<ServicePrice> findAllByTenantIdOrderBySortOrderAsc(UUID tenantId);

    List<ServicePrice> findAllByTenantIdAndServiceAndActiveTrueOrderBySortOrderAsc(UUID tenantId, ServiceCode service);

    Optional<ServicePrice> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByTenantId(UUID tenantId);
}
