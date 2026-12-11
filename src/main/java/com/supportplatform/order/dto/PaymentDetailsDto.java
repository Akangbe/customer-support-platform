package com.supportplatform.order.dto;

import com.supportplatform.order.TenantPaymentDetails;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request and response: the bank account customers pay into. */
public record PaymentDetailsDto(
        @NotBlank @Size(min = 2, max = 100) String accountName,
        @NotBlank @Pattern(regexp = "[0-9]{10}", message = "must be 10 digits") String accountNumber,
        @NotBlank @Size(min = 2, max = 100) String bankName
) {
    public static PaymentDetailsDto from(TenantPaymentDetails details) {
        return new PaymentDetailsDto(details.getAccountName(), details.getAccountNumber(), details.getBankName());
    }
}
