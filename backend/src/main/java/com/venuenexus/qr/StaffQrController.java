package com.venuenexus.qr;

import com.venuenexus.qr.QrResults.IssuedQr;
import com.venuenexus.qr.QrResults.QrSheetLink;
import com.venuenexus.qr.QrResults.RevokeResult;
import com.venuenexus.qr.dto.IssueQrResponse;
import com.venuenexus.qr.dto.QrSheetResponse;
import com.venuenexus.qr.dto.RevokeQrResponse;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Staff QR management endpoints protected by Keycloak OAuth2 JWT + {@link com.venuenexus.security.StaffContextFilter}.
 */
@RestController
@RequestMapping("/api/v1/staff/resources/{id}")
@PreAuthorize("hasAnyRole('VENUE_MANAGER', 'TENANT_ADMIN')")
public class StaffQrController {

    private final QrCredentialService service;

    public StaffQrController(QrCredentialService service) {
        this.service = service;
    }

    @PostMapping("/qr")
    public ResponseEntity<IssueQrResponse> issue(@PathVariable("id") UUID resourceId) {
        return issued(service.issue(resourceId));
    }

    @PostMapping("/qr/reissue")
    public ResponseEntity<IssueQrResponse> reissue(@PathVariable("id") UUID resourceId) {
        return issued(service.reissue(resourceId));
    }

    @PostMapping("/qr/revoke")
    public ResponseEntity<RevokeQrResponse> revoke(@PathVariable("id") UUID resourceId) {
        RevokeResult result = service.revoke(resourceId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new RevokeQrResponse(result.revoked(), result.sessionsRevoked()));
    }

    @GetMapping("/qr-sheet")
    public ResponseEntity<QrSheetResponse> sheet(
            @PathVariable("id") UUID resourceId,
            @RequestParam(name = "format", required = false) String format) {
        QrSheetLink link = service.sheetLink(resourceId, QrSheetFormat.parse(format));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new QrSheetResponse(link.url(), link.format().extension(), link.expiresInSeconds()));
    }

    private static ResponseEntity<IssueQrResponse> issued(IssuedQr issued) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new IssueQrResponse(
                        issued.qrCredentialId(),
                        issued.qrToken(),
                        issued.qrUrl(),
                        issued.issuedAt()));
    }
}
