package com.venuenexus.cart.controller;
import com.venuenexus.cart.dto.*;
import com.venuenexus.cart.service.CartService;
import com.venuenexus.common.context.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/customer/cart")
public class CustomerCartController {
 private final CartService service; private final RequestContextResolver contexts;
 @GetMapping public CartResponse get(HttpServletRequest r){AuthContext c=contexts.resolveCustomerContext(r);return service.get(c.tenantId(),c.sessionId());}
 @PostMapping("/items") public CartResponse add(@Valid @RequestBody CartItemRequest item,HttpServletRequest r){AuthContext c=contexts.resolveCustomerContext(r);return service.add(c.tenantId(),c.sessionId(),item);}
 @DeleteMapping("/items/{menuItemId}") public CartResponse remove(@PathVariable UUID menuItemId,HttpServletRequest r){AuthContext c=contexts.resolveCustomerContext(r);return service.remove(c.tenantId(),c.sessionId(),menuItemId);}
 @PatchMapping("/items/{menuItemId}")
 public CartResponse update(
         @PathVariable UUID menuItemId,
         @RequestBody java.util.Map<String,Object> payload,
         HttpServletRequest r) {
     AuthContext c = contexts.resolveCustomerContext(r);
     Integer quantity = payload.get("quantity") == null
             ? null
             : Integer.valueOf(payload.get("quantity").toString());
     String notes = payload.get("notes") == null ? null : payload.get("notes").toString();
     return service.update(c.tenantId(), c.sessionId(), menuItemId, quantity, notes);
 }
}
