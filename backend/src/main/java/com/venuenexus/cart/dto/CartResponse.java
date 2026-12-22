package com.venuenexus.cart.dto;

import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.cart.entity.ServerSideCart;

import java.util.List;
import java.util.UUID;

public record CartResponse(UUID id, UUID sessionId, long subtotalPaise, String currency, List<Item> items) {
    public record Item(UUID menuItemId, String name, int quantity, long unitPricePaise,
                       long lineTotalPaise, String notes) { }

    public static CartResponse from(ServerSideCart cart, List<CartItem> cartItems) {
        List<Item> responseItems = cartItems.stream()
                .map(item -> new Item(item.getMenuItemId(),
                        item.getMenuItem() == null ? null : item.getMenuItem().getName(),
                        item.getQuantity(), item.getUnitPricePaise(), item.getLineTotalPaise(), item.getNotes()))
                .toList();
        return new CartResponse(cart.getId(), cart.getSessionId(), cart.getSubtotalPaise(), cart.getCurrency(), responseItems);
    }
}
