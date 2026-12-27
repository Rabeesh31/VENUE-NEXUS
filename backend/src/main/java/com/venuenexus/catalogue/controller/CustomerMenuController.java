package com.venuenexus.catalogue.controller;
import com.venuenexus.catalogue.dto.MenuItemResponse;
import com.venuenexus.catalogue.service.CatalogueService;
import com.venuenexus.common.context.*;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/customer/menu")
public class CustomerMenuController {
 private final CatalogueService service; private final RequestContextResolver contexts;
 @GetMapping
 public Map<String,List<MenuItemResponse>> menu(
         @RequestParam(required = false) UUID venueId,
         HttpServletRequest req) {
     AuthContext c = contexts.resolveCustomerContext(req);
     UUID resolvedVenueId = venueId != null
             ? venueId
             : c.allowedVenueIds().stream().findFirst().orElseThrow();
     return service.customerMenu(c.tenantId(), resolvedVenueId, c.sessionId());
 }
}
