package com.venuenexus.hotel.service;

import static com.venuenexus.hotel.service.Hotel.*;
import java.time.*;
import java.util.*;
import java.sql.Timestamp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.scheduling.annotation.Scheduled;

/** At-least-once delivery. The same event ID is used on each retry. */
@org.springframework.stereotype.Component
@ConditionalOnProperty(name={"nexus.hotel.enabled","nexus.hotel.live","nexus.hotel.relay-enabled"},havingValue="true")
public class HotelEventRelay {
    private final Hotel h;
    private final HotelBridge bridge;
    private final Producer<String,String> publisher;
    private final String stays,requests,tickets;

    @org.springframework.context.annotation.Bean(destroyMethod="close")
    static Producer<String,String> hotelProducer(@Value("${REDPANDA_BOOTSTRAP_SERVERS}") String servers) {
        return new KafkaProducer<>(Map.of("bootstrap.servers",servers,"acks","all","enable.idempotence",true,
            "max.block.ms",5000,"delivery.timeout.ms",15000,"request.timeout.ms",10000),
            new StringSerializer(),new StringSerializer());
    }

    public HotelEventRelay(Hotel h,HotelBridge bridge,
            @org.springframework.beans.factory.annotation.Qualifier("hotelProducer") Producer<String,String> publisher,
            @Value("${nexus.events.stays-topic:stays}") String stays,
            @Value("${nexus.events.requests-topic:requests}") String requests,
            @Value("${nexus.events.tickets-topic:tickets}") String tickets) {
        this.h=h; this.bridge=bridge; this.publisher=publisher;
        this.stays=stays; this.requests=requests; this.tickets=tickets;
    }
    @Scheduled(fixedDelayString="${nexus.events.relay-interval-ms:1000}")
    public void poll() { bridge.forEachVenue(this::publish); }

    void publish(Scope scope) {
        for(var row:h.db.queryForList("""
            select id, event_type,aggregate_id,payload::text as body from outbox_event
            where tenant_id=? and location_id=? and status in ('PENDING','FAILED')
            and (event_type like 'stay.%' or event_type like 'request.%' or event_type='ticket.late')
            and (last_attempt_at is null or last_attempt_at<now()-interval '10 seconds')
            order by created_at,id limit 25 for update skip locked
            """,scope.tenant(),scope.venue())) {
            String type=(String)row.get("event_type");
            String topic=type.startsWith("stay.")?stays:type.startsWith("request.")?requests:tickets;
            String id=row.get("id").toString(), aggregate=row.get("aggregate_id").toString();
            var message=new ProducerRecord<String,String>(topic,scope.tenant()+":"+aggregate,(String)row.get("body"));
            Map.of("X-Event-Id",id,"X-Event-Type",type,"X-Tenant-Id",scope.tenant().toString(),
                "X-Aggregate-Id",aggregate,"X-Trace-Id",id).forEach((key,value)->
                    message.headers().add(key,value.getBytes(StandardCharsets.UTF_8)));
            try {
                publisher.send(message).get(16,TimeUnit.SECONDS);
            } catch(InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during hotel delivery",ex);
            } catch(Exception failure) {
                h.db.update("""
                    update outbox_event set attempts=attempts+1,last_attempt_at=now(),
                    status=case when attempts>=4 then 'DEAD_LETTER' else 'FAILED' end where tenant_id=? and id=?
                    """,scope.tenant(),row.get("id"));
                h.metrics.counter("hotel_delivery_failures").increment();
                return;
            }
            h.db.update("""
                update outbox_event set attempts=attempts+1,last_attempt_at=now(),published_at=now(),status='PUBLISHED'
                where tenant_id=? and id=?
                """,scope.tenant(),row.get("id"));
        }
    }
}
