package com.venuenexus.order.controller;
import com.venuenexus.common.context.*;
import com.venuenexus.order.dto.PlaceOrderResponse;
import com.venuenexus.order.service.OrderService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/customer/orders")
public class CustomerOrderController {
 private final OrderService service; private final RequestContextResolver contexts;
 @PostMapping public PlaceOrderResponse place(@RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest r){AuthContext c=contexts.resolveCustomerContext(r);return service.place(c.tenantId(),c.sessionId(),key);}
}
