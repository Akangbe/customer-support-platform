package com.supportplatform.order;

import com.supportplatform.whatsapp.CredentialConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

/**
 * One answer the customer gave. The value is encrypted at rest with the
 * same AES-GCM converter as the WhatsApp credentials: answers include the
 * NIN, date of birth, address and phone numbers.
 */
@Entity
@Table(name = "order_field")
public class OrderField {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "field_key", nullable = false, length = 60)
    private String key;

    @Column(nullable = false, length = 100)
    private String label;

    @Column(nullable = false, length = 60)
    private String section;

    @Convert(converter = CredentialConverter.class)
    @Column(name = "value_encrypted", nullable = false, columnDefinition = "TEXT")
    private String value;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected OrderField() {
    }

    public OrderField(UUID tenantId, UUID orderId, String key, String label, String section, String value, int sortOrder) {
        this.tenantId = tenantId;
        this.orderId = orderId;
        this.key = key;
        this.label = label;
        this.section = section;
        this.value = value;
        this.sortOrder = sortOrder;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public String getKey() { return key; }
    public String getLabel() { return label; }
    public String getSection() { return section; }
    public String getValue() { return value; }
    public int getSortOrder() { return sortOrder; }
}
