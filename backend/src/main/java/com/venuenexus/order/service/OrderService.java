package com.venuenexus.order.service;

import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.cart.entity.ServerSideCart;
import com.venuenexus.cart.repository.CartItemRepository;
import com.venuenexus.cart.repository.ServerSideCartRepository;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.order.dto.PlaceOrderResponse;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderItem;
import com.venuenexus.order.entity.OrderStatus;
import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.port.OutboxPort;
import com.venuenexus.session.service.ActiveSessionValidator;
import com.venuenexus.session.service.CustomerSessionView;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final ActiveSessionValidator sessions;
    private final ServerSideCartRepository carts;
    private final CartItemRepository cartItems;
    private final MenuItemRepository menuItems;
    private final CustomerOrderRepository orders;
    private final OutboxPort outbox;
    private final EntityManager entityManager;

    @Transactional
    public PlaceOrderResponse place(UUID tenantId, UUID sessionId, String idempotencyKey) {
        String key = validateIdempotencyKey(idempotencyKey);

        var existing = orders.findDetailedByTenantIdAndSessionIdAndIdempotencyKey(tenantId, sessionId, key);
        if (existing.isPresent()) {
            return PlaceOrderResponse.from(existing.get());
        }

        CustomerSessionView session = sessions.requireActiveSession(tenantId, sessionId);
        ServerSideCart cart = carts.findDetailedByTenantIdAndSessionId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.CART_EMPTY));
        if (cart.getItems().isEmpty()) {
            throw new ApiException(ErrorCode.CART_EMPTY);
        }

        CustomerOrder order = CustomerOrder.builder()
        .tenantId(tenantId)
        .venueId(session.venueId())
        .sessionId(sessionId)
        .idempotencyKey(key)
        .currency("INR")
        .totalPaise(0L)
        .status(OrderStatus.PLACED)
        .build();

entityManager.persist(order);
entityManager.flush();

        long totalPaise = 0L;
        for (CartItem cartItem : cart.getItems()) {
            MenuItem menuItem = menuItems.findByTenantIdAndVenueIdAndId(tenantId, session.venueId(), cartItem.getMenuItemId())
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Menu item not found."));
            if (!menuItem.isAvailable()) {
                throw new ApiException(ErrorCode.MENU_ITEM_UNAVAILABLE,
                        "A cart item is no longer available: " + menuItem.getName());
            }

            long lineTotalPaise = Math.multiplyExact(menuItem.getPricePaise(), cartItem.getQuantity());
            totalPaise = Math.addExact(totalPaise, lineTotalPaise);
           OrderItem item = OrderItem.builder()
        .tenantId(tenantId)
        .orderId(order.getId())
        .order(order)
        .menuItemId(menuItem.getId())
        .nameSnapshot(menuItem.getName())
        .unitPricePaise(menuItem.getPricePaise())
        .quantity(cartItem.getQuantity())
        .lineTotalPaise(lineTotalPaise)
        .departmentSnapshot(menuItem.getDepartment())
        .notes(cartItem.getNotes())
        .build();

order.getItems().add(item);
entityManager.persist(item);
        }

        order.setTotalPaise(totalPaise);
        entityManager.flush();
        CustomerOrder savedOrder = order;
        appendOrderPlacedEvent(tenantId, session.venueId(), savedOrder.getId(), sessionId, totalPaise);

        cartItems.deleteByTenantIdAndCartId(tenantId, cart.getId());
        cart.setSubtotalPaise(0L);
        cart.getItems().clear();

        return PlaceOrderResponse.from(savedOrder);
    }

    private String validateIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank() || rawKey.trim().length() > 64) {
            throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                    "A valid Idempotency-Key header is required (maximum 64 characters).");
        }
        return rawKey.trim();
    }

    private void appendOrderPlacedEvent(UUID tenantId, UUID venueId, UUID orderId, UUID sessionId, long totalPaise) {
        outbox.append(new OutboxPort.OutboxEntry(
                tenantId,
                venueId,
                "order.placed",
                "customer_order",
                orderId.toString(),
                null,
                "CUSTOMER_SESSION",
                sessionId.toString(),
                java.util.Map.of(
                        "orderId", orderId,
                        "sessionId", sessionId,
                        "totalPaise", totalPaise,
                        "status", OrderStatus.PLACED.name())));
    }
}
