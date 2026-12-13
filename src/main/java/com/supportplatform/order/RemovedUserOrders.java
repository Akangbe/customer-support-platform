package com.supportplatform.order;

import com.supportplatform.user.UserRemovedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Arrays;

/** Unassigns a removed person's open orders. Closed ones keep the name of who handled them. */
@Component
class RemovedUserOrders {

    private final CustomerOrderRepository orderRepository;

    RemovedUserOrders(CustomerOrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @EventListener
    void onUserRemoved(UserRemovedEvent event) {
        orderRepository.unassignAllFrom(event.tenantId(), event.userId(),
                Arrays.stream(OrderStatus.values()).filter(OrderStatus::isClosed).toList(), Instant.now());
    }
}
