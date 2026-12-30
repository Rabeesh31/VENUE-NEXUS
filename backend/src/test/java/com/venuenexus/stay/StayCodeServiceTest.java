package com.venuenexus.stay;

import com.venuenexus.stay.config.StayProperties;
import com.venuenexus.stay.service.StayCodeService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StayCodeServiceTest {

    private final StayCodeService service =
            new StayCodeService("test-pepper-at-least-32-chars-long!!", new StayProperties(6, 15, 4));

    @Test
    void issuesSixDigitCodeWith64CharHexHashAndRedactedToString() {
        StayCodeService.IssuedCode issued = service.issue();
        assertThat(issued.plainCode()).matches("^[0-9]{6}$");
        assertThat(issued.hash()).matches("^[0-9a-f]{64}$");
        assertThat(issued.toString()).doesNotContain(issued.plainCode()).doesNotContain(issued.hash());
        assertThat(service.verify(issued.plainCode(), issued.hash())).isTrue();
        assertThat(service.verify("000000".equals(issued.plainCode()) ? "111111" : "000000", issued.hash())).isFalse();
    }

    @Test
    void rejectsNullOrMalformedHash() {
        assertThat(service.verify(null, "0".repeat(64))).isFalse();
        assertThat(service.verify("123456", "short")).isFalse();
    }
}
