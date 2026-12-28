package com.venuenexus.otp;

import com.venuenexus.common.web.ClientContextResolver;
import com.venuenexus.otp.OtpResults.OtpRequestResult;
import com.venuenexus.otp.OtpResults.OtpVerifyResult;
import com.venuenexus.otp.service.OtpService;
import com.venuenexus.otp.dto.OtpRequestBody;
import com.venuenexus.otp.dto.OtpRequestResponse;
import com.venuenexus.otp.dto.OtpVerifyBody;
import com.venuenexus.otp.dto.OtpVerifyResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated customer OTP request and verify endpoints.
 */
@RestController
@RequestMapping("/api/v1/customer/otp")
public class OtpController {

    private final OtpService otpService;
    private final ClientContextResolver clientContextResolver;

    public OtpController(OtpService otpService, ClientContextResolver clientContextResolver) {
        this.otpService = Objects.requireNonNull(otpService);
        this.clientContextResolver = Objects.requireNonNull(clientContextResolver);
    }

    @PostMapping("/request")
    public ResponseEntity<OtpRequestResponse> request(
            @Valid @RequestBody OtpRequestBody body,
            HttpServletRequest httpRequest
    ) {
        OtpRequestResult result = otpService.request(
                body.scanContext(),
                body.mobile(),
                clientContextResolver.resolve(httpRequest));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new OtpRequestResponse(
                        result.challengeId(),
                        result.maskedMobile(),
                        result.resendAfterSeconds(),
                        result.expiresInSeconds()));
    }

    @PostMapping("/verify")
    public ResponseEntity<OtpVerifyResponse> verify(@Valid @RequestBody OtpVerifyBody body) {
        OtpVerifyResult result = otpService.verify(body.challengeId(), body.otp());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new OtpVerifyResponse(result.sessionState(), result.sessionToken()));
    }
}
