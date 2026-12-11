package com.supportplatform.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantPaymentDetailsRepository extends JpaRepository<TenantPaymentDetails, UUID> {
}
