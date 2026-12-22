package com.venuenexus.cart.service;

import com.venuenexus.cart.dto.CartItemRequest;
import com.venuenexus.cart.dto.CartResponse;
import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.cart.entity.ServerSideCart;
import com.venuenexus.cart.repository.CartItemRepository;
import com.venuenexus.cart.repository.ServerSideCartRepository;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.service.ActiveSessionValidator;
import com.venuenexus.session.service.CustomerSessionView;
import com.venuenexus.port.CartPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CartService implements CartPort {
    private static final int MAX_QUANTITY_PER_ITEM = 20;

    private final ServerSideCartRepository carts;
    private final CartItemRepository items;
    private final MenuItemRepository menu;
    private final ActiveSessionValidator sessions;

    @Transactional
    public CartResponse get(UUID tenantId, UUID sessionId) {
        CustomerSessionView session = sessions.requireActiveSession(tenantId, sessionId);
        ServerSideCart cart = findOrCreateCart(tenantId, session);
        return responseAfterRepricing(cart);
    }

    @Transactional
    public CartResponse add(UUID tenantId, UUID sessionId, CartItemRequest request) {
        CustomerSessionView session = sessions.requireActiveSession(tenantId, sessionId);
        ServerSideCart cart = findOrCreateCart(tenantId, session);
        MenuItem menuItem = menu.findByTenantIdAndVenueIdAndId(tenantId, session.venueId(), request.menuItemId())
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Menu item not found."));
        if (!menuItem.isAvailable()) {
            throw new ApiException(ErrorCode.MENU_ITEM_UNAVAILABLE);
        }
        int requested = request.quantity();
        if (requested < 1 || requested > MAX_QUANTITY_PER_ITEM) {
            throw new ApiException(ErrorCode.INVALID_QUANTITY, "Quantity must be between 1 and 20.");
        }

        CartItem item = items.findByTenantIdAndCartIdAndMenuItemId(tenantId, cart.getId(), menuItem.getId())
                .orElseGet(() -> CartItem.builder()
                        .tenantId(tenantId)
                        .cartId(cart.getId())
                        .menuItemId(menuItem.getId())
                        .quantity(0)
                        .unitPricePaise(menuItem.getPricePaise())
                        .lineTotalPaise(0L)
                        .build());
        int newQuantity = item.getQuantity() + requested;
        if (newQuantity > MAX_QUANTITY_PER_ITEM) {
            throw new ApiException(ErrorCode.INVALID_QUANTITY, "The total quantity of this item cannot exceed 20.");
        }
        item.setQuantity(newQuantity);
        item.setNotes(request.notes());
        item.setUnitPricePaise(menuItem.getPricePaise());
        item.setLineTotalPaise(Math.multiplyExact(menuItem.getPricePaise(), newQuantity));
        items.save(item);
        return responseAfterRepricing(cart);
    }

    @Transactional
    public CartResponse remove(UUID tenantId, UUID sessionId, UUID menuItemId) {
        sessions.requireActiveSession(tenantId, sessionId);
        ServerSideCart cart = carts.findByTenantIdAndSessionId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.CART_NOT_FOUND));
        items.findByTenantIdAndCartIdAndMenuItemId(tenantId, cart.getId(), menuItemId).ifPresent(items::delete);
        return responseAfterRepricing(cart);
    }

    @Transactional
    public CartResponse update(
            UUID tenantId,
            UUID sessionId,
            UUID menuItemId,
            Integer quantity,
            String notes) {
        sessions.requireActiveSession(tenantId, sessionId);
        ServerSideCart cart = carts.findByTenantIdAndSessionId(tenantId, sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.CART_NOT_FOUND));
        CartItem item = items.findByTenantIdAndCartIdAndMenuItemId(tenantId, cart.getId(), menuItemId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Cart item not found."));
        if (quantity != null) {
            if (quantity < 1 || quantity > MAX_QUANTITY_PER_ITEM) {
                throw new ApiException(ErrorCode.INVALID_QUANTITY, "Quantity must be between 1 and 20.");
            }
            item.setQuantity(quantity);
        }
        if (notes != null) {
            if (notes.length() > 200) {
                throw new ApiException(ErrorCode.MALFORMED_REQUEST, "Notes must be 200 characters or fewer.");
            }
            item.setNotes(notes);
        }
        items.save(item);
        return responseAfterRepricing(cart);
    }

    @Override
    public void clear(UUID tenantId, UUID sessionId) {
        carts.findByTenantIdAndSessionId(tenantId, sessionId).ifPresent(cart -> {
            items.deleteByTenantIdAndCartId(tenantId, cart.getId());
            carts.delete(cart);
        });
    }

    private ServerSideCart findOrCreateCart(UUID tenantId, CustomerSessionView session) {
        return carts.findDetailedByTenantIdAndSessionId(tenantId, session.id())
                .orElseGet(() -> carts.save(ServerSideCart.builder()
                        .tenantId(tenantId)
                        .venueId(session.venueId())
                        .sessionId(session.id())
                        .subtotalPaise(0L)
                        .currency("INR")
                        .build()));
    }

    private CartResponse responseAfterRepricing(ServerSideCart cart) {
        var cartItems = items.findByTenantIdAndCartIdOrderByCreatedAtAsc(cart.getTenantId(), cart.getId());
        long subtotal = 0L;
        for (CartItem item : cartItems) {
            MenuItem current = menu.findByTenantIdAndVenueIdAndId(cart.getTenantId(), cart.getVenueId(), item.getMenuItemId())
                    .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Cart item no longer exists."));
            item.setUnitPricePaise(current.getPricePaise());
            item.setLineTotalPaise(Math.multiplyExact(current.getPricePaise(), item.getQuantity()));
            subtotal = Math.addExact(subtotal, item.getLineTotalPaise());
        }
        cart.setSubtotalPaise(subtotal);
        return CartResponse.from(cart, cartItems);
    }
}
