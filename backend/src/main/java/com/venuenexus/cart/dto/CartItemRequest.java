package com.venuenexus.cart.dto;
import jakarta.validation.constraints.*;
import java.util.UUID;
public record CartItemRequest(@NotNull UUID menuItemId,@Min(1) @Max(20) int quantity,@Size(max=200) String notes) {}
