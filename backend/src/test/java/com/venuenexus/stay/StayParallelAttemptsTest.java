package com.venuenexus.stay;

import com.venuenexus.common.error.ApiException;
import com.venuenexus.common.error.ErrorCode;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.stay.entity.Stay;
import com.venuenexus.stay.entity.StayStatus;
import com.venuenexus.stay.repository.StayRepository;
import com.venuenexus.stay.service.ScanClaims;
import com.venuenexus.stay.service.ScanContextVerifier;
import com.venuenexus.stay.service.StayCodeService;
import com.venuenexus.stay.service.StayVerificationService;
import com.venuenexus.support.TestJwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestJwtConfig.class)
class StayParallelAttemptsTest {

    @Autowired private StayRepository stayRepository;
    @Autowired private CustomerSessionRepository sessionRepository;
    @Autowired private StayCodeService stayCodeService;
    @Autowired private ScanContextVerifier scanContextVerifier;
    @Autowired private StayVerificationService stayVerificationService;

    @Test
    void twentyParallelWrongAttemptsLockStayAfterThree() throws Exception {
        sessionRepository.deleteAll();
        stayRepository.deleteAll();

        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        var issued = stayCodeService.issue();
        String wrong = issued.plainCode().equals("000000") ? "111111" : "000000";
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        Stay stay = stayRepository.save(Stay.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .resourceId(resourceId)
                .guestName("Parallel Test")
                .stayCodeHash(issued.hash())
                .checkInAt(now.minusHours(1))
                .checkOutAt(now.plusDays(1))
                .status(StayStatus.ACTIVE)
                .createdBy(UUID.randomUUID())
                .build());

        String scanCtx = scanContextVerifier.sign(new ScanClaims(tenantId, venueId, resourceId, Instant.now().plusSeconds(600)));

        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger invalidCount = new AtomicInteger();
        AtomicInteger lockedCount = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await();
                        stayVerificationService.verify(scanCtx, wrong);
                    } catch (ApiException ex) {
                        if (ex.getErrorCode() == ErrorCode.STAY_CODE_INVALID) {
                            invalidCount.incrementAndGet();
                        } else if (ex.getErrorCode() == ErrorCode.STAY_LOCKED) {
                            lockedCount.incrementAndGet();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
            }
            ready.await();
            go.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        Stay reloaded = stayRepository.findById(stay.getId()).orElseThrow();
        assertThat(reloaded.getLockedUntil()).isNotNull();
        assertThat(invalidCount.get()).isEqualTo(2);
        assertThat(lockedCount.get()).isEqualTo(18);
    }
}
