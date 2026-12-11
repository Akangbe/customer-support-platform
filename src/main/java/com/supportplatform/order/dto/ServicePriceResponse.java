package com.supportplatform.order.dto;

import com.supportplatform.order.ServiceCode;
import com.supportplatform.order.ServicePrice;

import java.util.UUID;

public record ServicePriceResponse(UUID id, ServiceCode service, String option, boolean isMedical, long priceKobo,
                                   boolean active, int sortOrder) {
    public static ServicePriceResponse from(ServicePrice price) {
        return new ServicePriceResponse(price.getId(), price.getService(), price.getOption(), price.isMedical(),
                price.getPriceKobo(), price.isActive(), price.getSortOrder());
    }
}
