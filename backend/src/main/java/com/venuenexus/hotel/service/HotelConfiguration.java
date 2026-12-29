package com.venuenexus.hotel.service;

import java.util.*;
import java.time.*;
import java.sql.Timestamp;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.annotation.Transactional;
import static com.venuenexus.hotel.service.Hotel.*;

import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name="nexus.hotel.enabled",havingValue="true")
class HotelConfiguration {
    @Bean Hotel hotel(JdbcTemplate db,io.micrometer.core.instrument.MeterRegistry metrics,
                      com.venuenexus.audit.service.AuditLogService audit) {
        return new Hotel(db,Clock.systemUTC(),metrics,audit,new com.fasterxml.jackson.databind.ObjectMapper());
    }
    @Bean AssignmentService assignmentService(Hotel h,StringRedisTemplate redis,
            @Value("${nexus.assignment.default-rule:LEAST_LOADED}") String fallback) {
        return new AssignmentService(h,key->Objects.requireNonNull(redis.opsForValue().increment(key)),fallback);
    }
    @Bean RequestWorkflowService requestWorkflowService(Hotel h,AssignmentService assignment,
            @Value("${nexus.request.confirm-window-minutes:30}") int minutes) {
        return new RequestWorkflowService(h,assignment,minutes);
    }
    @Bean StayService stayService(Hotel h,HotelBridge b,RequestWorkflowService w,@Value("${nexus.stay.max-sessions:4}") int max) {
        return new StayService(h,b,w,max);
    }
    @Bean SlaService slaService(Hotel h,@Value("${nexus.sla.escalation-minutes:15}") int delay) {
        return new SlaService(h,delay);
    }
    @Bean HotelJobs hotelJobs(Hotel h,HotelBridge b,StayService st,AssignmentService a,RequestWorkflowService w,
                              SlaService sla,@Value("${nexus.ticket.late-after-minutes:10}") int late) {
        return new HotelJobs(h,b,st,a,w,sla,late);
    }
}
