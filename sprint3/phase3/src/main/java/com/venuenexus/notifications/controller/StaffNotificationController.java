package com.venuenexus.notifications.controller;

import com.venuenexus.notifications.service.NotificationQueryService;
import com.venuenexus.security.ScopeContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Staff notification endpoints ({@code GET /staff/notifications}, {@code POST /staff/notifications/{id}/read}).
 */
@RestController
@RequestMapping("/api/v1/staff/notifications")
public class StaffNotificationController {

    private final NotificationQueryService queryService;

    public StaffNotificationController(NotificationQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
    public NotificationQueryService.NotificationPage listNotifications(@RequestParam(required = false) UUID venueId) {
        return queryService.listForStaff(ScopeContext.require(), venueId);
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','VENUE_MANAGER','SUPERVISOR','STAFF')")
    public Map<String, Object> markRead(@PathVariable UUID id) {
        queryService.markRead(ScopeContext.require(), id);
        return Map.of("notificationId", id, "read", true);
    }
}
