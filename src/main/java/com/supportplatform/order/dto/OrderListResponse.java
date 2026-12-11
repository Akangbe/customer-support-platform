package com.supportplatform.order.dto;

import com.supportplatform.order.OrderStatus;

import java.util.List;
import java.util.Map;

public record OrderListResponse(List<OrderSummaryResponse> items, long total, int page, int size,
                                Map<OrderStatus, Long> countsByStatus) {
}
