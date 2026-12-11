package com.supportplatform.order.dto;

import com.supportplatform.order.ServiceCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code priceKobo}: at most ₦10,000,000. */
public record ServicePriceRequest(
        @NotNull ServiceCode service,
        @Size(max = 60) String option,
        boolean isMedical,
        @Min(100) @Max(1_000_000_000L) long priceKobo,
        boolean active,
        @Min(0) @Max(10_000) int sortOrder
) {
}
