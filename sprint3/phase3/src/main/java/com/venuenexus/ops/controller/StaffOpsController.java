package com.venuenexus.ops.controller;

import com.venuenexus.ops.service.OpsLiveService;
import com.venuenexus.security.ScopeContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Staff live operations dashboard and attention list endpoints ({@code OPS_VIEW}, TR-3-11, Step 3.6).
 */
@RestController
@RequestMapping("/api/v1/staff/ops")
public class StaffOpsController {

    private final OpsLiveService opsLiveService;

    public StaffOpsController(OpsLiveService opsLiveService) {
        this.opsLiveService = opsLiveService;
    }

    @GetMapping("/live")
    @PreAuthorize("hasAuthority('OPS_VIEW')")
    public OpsLiveService.LiveOpsView live(@RequestParam UUID venueId) {
        return opsLiveService.getLiveSummary(ScopeContext.require(), venueId);
    }

    @GetMapping("/attention")
    @PreAuthorize("hasAuthority('OPS_VIEW')")
    public OpsLiveService.AttentionView attention(@RequestParam UUID venueId) {
        return opsLiveService.getAttention(ScopeContext.require(), venueId);
    }
}
