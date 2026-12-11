package com.supportplatform.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/**
 * One price the bot may quote. {@code option} is the place the price is
 * for ("Lagos or Abuja", "Other states", a PPA state) or {@code null} when
 * one price covers everywhere; {@code isMedical} marks the price for medical
 * professionals. Amounts are in kobo, so no rounding ever happens.
 */
@Entity
@Table(name = "service_price")
public class ServicePrice {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ServiceCode service;

    @Column(length = 60)
    private String option;

    @Column(name = "is_medical", nullable = false)
    private boolean medical;

    @Column(name = "price_kobo", nullable = false)
    private long priceKobo;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ServicePrice() {
    }

    public ServicePrice(UUID tenantId, ServiceCode service, String option, boolean medical, long priceKobo,
                        boolean active, int sortOrder) {
        this.tenantId = tenantId;
        this.createdAt = Instant.now();
        update(service, option, medical, priceKobo, active, sortOrder);
    }

    public void update(ServiceCode service, String option, boolean medical, long priceKobo, boolean active, int sortOrder) {
        this.service = service;
        this.option = option == null || option.isBlank() ? null : option.trim();
        this.medical = medical;
        this.priceKobo = priceKobo;
        this.active = active;
        this.sortOrder = sortOrder;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public ServiceCode getService() { return service; }
    public String getOption() { return option; }
    public boolean isMedical() { return medical; }
    public long getPriceKobo() { return priceKobo; }
    public boolean isActive() { return active; }
    public int getSortOrder() { return sortOrder; }
}
