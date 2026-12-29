package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import org.springframework.scheduling.annotation.Scheduled;

public class HotelJobs {
    private final Hotel h;
    private final HotelBridge bridge;
    private final StayService stays;
    private final AssignmentService assignment;
    private final RequestWorkflowService workflow;
    private final SlaService sla;
    private final int late;
    HotelJobs(Hotel h,HotelBridge bridge,StayService stays,AssignmentService assignment,
              RequestWorkflowService workflow,SlaService sla,int late) {
        this.h=h; this.bridge=bridge; this.stays=stays; this.assignment=assignment;
        this.workflow=workflow; this.sla=sla; this.late=late;
    }
    @Scheduled(fixedDelayString="${nexus.stay.expiry-job-seconds:60}",timeUnit=java.util.concurrent.TimeUnit.SECONDS)
    public void expire() { bridge.forEachVenue(stays::expire); }
    @Scheduled(fixedDelayString="${nexus.sla.job-seconds:30}",timeUnit=java.util.concurrent.TimeUnit.SECONDS)
    public void breach() { bridge.forEachVenue(sla::sweep); }
    @Scheduled(fixedDelay=60000)
    public void maintain() {
        bridge.forEachVenue(workflow::confirmDue);
        bridge.forEachVenue(assignment::retry);
        bridge.forEachVenue(this::lateTickets);
    }
    void lateTickets(Scope s) {
        for(var t:h.db.queryForList("""
            select id,department,order_id from department_ticket t where tenant_id=? and venue_id=? and status='NEW'
            and created_at<? and not exists(select 1 from outbox_event e where e.event_type='ticket.late'
            and e.aggregate_id=t.id::text and e.tenant_id=t.tenant_id) for update skip locked
            """,s.tenant(),s.venue(),Timestamp.from(h.clock.instant().minusSeconds(late*60L)))) {
            UUID id=(UUID)t.get("id");
            // Stable event identity also protects two overlapping scheduler snapshots.
            h.ticket(s,id,t);
        }
    }
}
