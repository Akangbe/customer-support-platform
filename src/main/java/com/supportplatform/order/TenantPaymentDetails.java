package com.supportplatform.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** The bank account the bot tells customers to pay into. One per tenant. */
@Entity
@Table(name = "tenant_payment_details")
public class TenantPaymentDetails {

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "account_name", nullable = false, length = 100)
    private String accountName;

    @Column(name = "account_number", nullable = false, length = 10)
    private String accountNumber;

    @Column(name = "bank_name", nullable = false, length = 100)
    private String bankName;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenantPaymentDetails() {
    }

    public TenantPaymentDetails(UUID tenantId, String accountName, String accountNumber, String bankName) {
        this.tenantId = tenantId;
        update(accountName, accountNumber, bankName);
    }

    public void update(String accountName, String accountNumber, String bankName) {
        this.accountName = accountName.trim();
        this.accountNumber = accountNumber.trim();
        this.bankName = bankName.trim();
        this.updatedAt = Instant.now();
    }

    public UUID getTenantId() { return tenantId; }
    public String getAccountName() { return accountName; }
    public String getAccountNumber() { return accountNumber; }
    public String getBankName() { return bankName; }
}
