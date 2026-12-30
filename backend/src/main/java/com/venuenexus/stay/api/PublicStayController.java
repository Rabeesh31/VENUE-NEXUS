package com.venuenexus.stay.api;

import com.venuenexus.stay.api.dto.VerifyStayRequest;
import com.venuenexus.stay.api.dto.VerifyStayResponse;
import com.venuenexus.stay.service.StayVerificationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/stays")
public class PublicStayController {

    private final StayVerificationService stayVerificationService;

    public PublicStayController(StayVerificationService stayVerificationService) {
        this.stayVerificationService = stayVerificationService;
    }

    @PostMapping("/verify")
    public VerifyStayResponse verify(@Valid @RequestBody VerifyStayRequest request) {
        return stayVerificationService.verify(request.scanContext(), request.stayCode());
    }
}
