package com.venuenexus.hotel.web;

import com.venuenexus.hotel.service.*;
import com.venuenexus.stay.api.dto.VerifyStayRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/public")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name={"nexus.hotel.enabled","nexus.hotel.live"},havingValue="true")
public class PublicStayController {
    private final StayVerificationService service;
    public PublicStayController(StayVerificationService service) { this.service=service; }
    record Scan(@NotBlank @Size(max=128) String qrToken) {
        public String toString() { return "Scan[redacted]"; }
    }
    @PostMapping("/qr/resolve")
    public ResponseEntity<?> resolve(@RequestBody @Valid Scan input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.resolve(input.qrToken()));
    }
    @PostMapping("/stays/verify")
    public ResponseEntity<?> verify(@RequestBody @Valid VerifyStayRequest input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.verify(input.scanContext(),input.stayCode()));
    }
    @ExceptionHandler(Hotel.Problem.class)
    public ResponseEntity<?> error(Hotel.Problem ex) {
        return ResponseEntity.status(ex.status).cacheControl(CacheControl.noStore()).body(Map.of("code",ex.getMessage()));
    }
}
