package com.venuenexus.stay.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyStayRequest(
        @NotBlank String scanContext,
        @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "Stay code must be 6 digits") String stayCode
) {
    @Override
    public String toString() {
        return "VerifyStayRequest[scanContext=<redacted>, stayCode=***]";
    }
}
