package com.venuenexus.qr;

import com.venuenexus.qr.QrResults.ResolvedQr;
import com.venuenexus.qr.dto.QrResolveRequest;
import com.venuenexus.qr.dto.QrResolveResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated public QR resolution endpoint.
 */
@RestController
@RequestMapping("/api/v1/public/qr")
public class PublicQrController {

    private final QrCredentialService service;

    public PublicQrController(QrCredentialService service) {
        this.service = service;
    }

    @PostMapping("/resolve")
    public ResponseEntity<QrResolveResponse> resolve(@Valid @RequestBody QrResolveRequest request) {
        ResolvedQr resolved = service.resolve(request.qrToken());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new QrResolveResponse(resolved.venueName(), resolved.resourceName(), resolved.scanContext()));
    }
}
