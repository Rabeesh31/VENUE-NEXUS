package com.venuenexus.db;

import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.security.SensitiveDataCryptoService;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.notification.entity.Notification;
import com.venuenexus.notification.entity.NotificationKind;
import com.venuenexus.notification.repository.NotificationRepository;
import com.venuenexus.ops.entity.ReconciliationRun;
import com.venuenexus.ops.entity.ReconciliationStatus;
import com.venuenexus.ops.repository.ReconciliationRunRepository;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderStatus;
import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.entity.WebhookEvent;
import com.venuenexus.payment.entity.WebhookOutcome;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.payment.repository.WebhookEventRepository;
import com.venuenexus.receipt.entity.Receipt;
import com.venuenexus.receipt.entity.ReceiptKind;
import com.venuenexus.receipt.repository.ReceiptRepository;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.entity.RefundStatus;
import com.venuenexus.refund.repository.RefundRepository;
import com.venuenexus.refund.RefundRequestService;
import com.venuenexus.receipt.repository.ReceiptCounterRepository;
import com.venuenexus.resource.entity.Resource;
import com.venuenexus.resource.repository.ResourceRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.settings.entity.LocationSetting;
import com.venuenexus.settings.entity.LocationSettingId;
import com.venuenexus.settings.repository.LocationSettingRepository;
import com.venuenexus.support.AbstractPostgresIntegrationTest;
import com.venuenexus.ticket.entity.DepartmentTicket;
import com.venuenexus.ticket.entity.TicketStatus;
import com.venuenexus.ticket.repository.DepartmentTicketRepository;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Organisation;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.LocationRepository;
import com.venuenexus.venue.repository.OrganisationRepository;
import com.venuenexus.venue.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

@SpringBootTest
class Sprint3ConstraintsAndOptimisticLockingIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private SensitiveDataCryptoService cryptoService;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private OrganisationRepository organisationRepository;
    @Autowired private LocationRepository locationRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private CustomerSessionRepository customerSessionRepository;
    @Autowired private CustomerOrderRepository customerOrderRepository;
    @Autowired private DepartmentTicketRepository departmentTicketRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private WebhookEventRepository webhookEventRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private RefundRequestService refundRequestService;
    @Autowired private ReceiptCounterRepository receiptCounterRepository;
    @Autowired private ReceiptRepository receiptRepository;
    @Autowired private ReconciliationRunRepository reconciliationRunRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private LocationSettingRepository locationSettingRepository;

    private UUID tenantId;
    private UUID venueId;
    private UUID resourceId;
    private UUID staff1Id;
    private UUID staff2Id;
    private UUID sessionId;
    private UUID orderId;
    private UUID menuItemId;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        jdbcTemplate.execute("DELETE FROM stock_level");
        jdbcTemplate.execute("DELETE FROM ai_suggestion");
        jdbcTemplate.execute("DELETE FROM feature_flag");
        jdbcTemplate.execute("DELETE FROM location_setting");
        jdbcTemplate.execute("DELETE FROM notification_read");
        jdbcTemplate.execute("DELETE FROM notification");
        jdbcTemplate.execute("DELETE FROM reconciliation_run");
        jdbcTemplate.execute("DELETE FROM receipt");
        jdbcTemplate.execute("DELETE FROM receipt_counter");
        jdbcTemplate.execute("DELETE FROM refund");
        jdbcTemplate.execute("DELETE FROM webhook_event");
        jdbcTemplate.execute("DELETE FROM payment_order_link");
        jdbcTemplate.execute("DELETE FROM payment");
        jdbcTemplate.execute("DELETE FROM staff_department");
        jdbcTemplate.execute("DELETE FROM ticket_item");
        jdbcTemplate.execute("DELETE FROM department_ticket");
        jdbcTemplate.execute("DELETE FROM order_status_history");
        jdbcTemplate.execute("DELETE FROM order_item");
        jdbcTemplate.execute("DELETE FROM customer_order");
        jdbcTemplate.execute("DELETE FROM cart_item");
        jdbcTemplate.execute("DELETE FROM server_side_cart");
        jdbcTemplate.execute("DELETE FROM menu_item");
        jdbcTemplate.execute("DELETE FROM customer_session");
        jdbcTemplate.execute("DELETE FROM otp_challenge");
        jdbcTemplate.execute("DELETE FROM qr_credential");
        jdbcTemplate.execute("DELETE FROM resource");
        jdbcTemplate.execute("DELETE FROM app_user");
        jdbcTemplate.execute("DELETE FROM department");
        jdbcTemplate.execute("DELETE FROM location");
        jdbcTemplate.execute("DELETE FROM organisation");
        jdbcTemplate.execute("DELETE FROM tenant");

        Tenant tenant = tenantRepository.save(Tenant.builder().name("S3 Constraint Tenant").status("ACTIVE").branding("{}").build());
        tenantId = tenant.getId();
        Organisation org = organisationRepository.save(Organisation.builder().tenantId(tenantId).name("S3 Org").status("ACTIVE").build());
        Location venue = locationRepository.save(Location.builder().tenantId(tenantId).organisationId(org.getId()).name("S3 Venue").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        venueId = venue.getId();
        Resource resource = resourceRepository.save(Resource.builder()
                .tenantId(tenantId).locationId(venueId).resourceCode("T10").displayName("Table 10")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build());
        resourceId = resource.getId();

        staff1Id = appUserRepository.save(AppUser.builder()
                .tenantId(tenantId).organisationId(org.getId()).locationId(venueId)
                .email("staff1@s3test.local").passwordHash("$2a$10$hash").displayName("Staff One")
                .role("STAFF").status("ACTIVE").available(true).build()).getId();
        staff2Id = appUserRepository.save(AppUser.builder()
                .tenantId(tenantId).organisationId(org.getId()).locationId(venueId)
                .email("manager1@s3test.local").passwordHash("$2a$10$hash").displayName("Manager One")
                .role("VENUE_MANAGER").status("ACTIVE").available(true).build()).getId();

        menuItemId = menuItemRepository.save(MenuItem.builder()
                .tenantId(tenantId).venueId(venueId).name("Paneer Tikka")
                .pricePaise(32000L).currency("INR").category("Starters").department("KITCHEN")
                .dietaryTags(List.of("VEG")).available(true).sortOrder(1).build()).getId();

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        sessionId = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantId).venueId(venueId).resourceId(resourceId)
                .mobileHash(cryptoService.hashMobile("+919800011122")).state(SessionState.ACTIVE)
                .activatedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build()).getId();

        orderId = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .orderNumber("A-0001").status(OrderStatus.PLACED)
                .totalPaise(32000L).currency("INR").idempotencyKey("s3-order-1").placedAt(now).build()).getId();
    }

    @Test
    void partialUniqueOpenPaymentIndexAllowsOnlyOneOpenPaymentPerSession() {
        Payment created = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(32000L)
                .status(PaymentStatus.CREATED).idempotencyKey("pay-1").build());

        // Second open payment (CREATED or PROCESSING) for same session must fail
        assertDataIntegrityViolation(() -> paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(32000L)
                .status(PaymentStatus.PROCESSING).idempotencyKey("pay-2").build()));

        // Cancel first payment -> now a new open payment IS allowed
        created.setStatus(PaymentStatus.CANCELLED);
        paymentRepository.save(created);

        Payment secondOpen = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(32000L)
                .status(PaymentStatus.CREATED).idempotencyKey("pay-3").build());
        assertThat(secondOpen.getId()).isNotNull();
    }

    @Test
    void optimisticLockingRejectsConcurrentUpdatesOnOrderTicketPaymentAndRefund() {
        // 1. CustomerOrder @Version
        CustomerOrder o1 = customerOrderRepository.findByTenantIdAndId(tenantId, orderId).orElseThrow();
        CustomerOrder o2 = customerOrderRepository.findByTenantIdAndId(tenantId, orderId).orElseThrow();
        o1.setStatus(OrderStatus.ACCEPTED);
        customerOrderRepository.save(o1);
        o2.setStatus(OrderStatus.REJECTED);
        assertThatThrownBy(() -> customerOrderRepository.save(o2)).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // 2. DepartmentTicket @Version
        DepartmentTicket ticket = departmentTicketRepository.save(DepartmentTicket.builder()
                .tenantId(tenantId).venueId(venueId).orderId(orderId)
                .department("KITCHEN").status(TicketStatus.NEW).resourceName("Table 10").build());
        DepartmentTicket t1 = departmentTicketRepository.findByTenantIdAndId(tenantId, ticket.getId()).orElseThrow();
        DepartmentTicket t2 = departmentTicketRepository.findByTenantIdAndId(tenantId, ticket.getId()).orElseThrow();
        t1.setStatus(TicketStatus.PREPARING);
        departmentTicketRepository.save(t1);
        t2.setStatus(TicketStatus.CANCELLED);
        assertThatThrownBy(() -> departmentTicketRepository.save(t2)).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // 3. Payment @Version
        Payment pay = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.RAZORPAY).amountPaise(32000L)
                .status(PaymentStatus.CREATED).idempotencyKey("opt-pay-1").build());
        Payment p1 = paymentRepository.findByTenantIdAndId(tenantId, pay.getId()).orElseThrow();
        Payment p2 = paymentRepository.findByTenantIdAndId(tenantId, pay.getId()).orElseThrow();
        p1.setStatus(PaymentStatus.PAID);
        p1.setPaidAt(OffsetDateTime.now(ZoneOffset.UTC));
        paymentRepository.save(p1);
        p2.setStatus(PaymentStatus.CANCELLED);
        assertThatThrownBy(() -> paymentRepository.save(p2)).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        // 4. Refund @Version
        Refund refund = refundRepository.save(Refund.builder()
                .tenantId(tenantId).venueId(venueId).paymentId(pay.getId())
                .amountPaise(10000L).reason("Wrong item").status(RefundStatus.REQUESTED)
                .requestedBy(staff1Id).idempotencyKey("opt-ref-1").build());
        Refund r1 = refundRepository.findByTenantIdAndId(tenantId, refund.getId()).orElseThrow();
        Refund r2 = refundRepository.findByTenantIdAndId(tenantId, refund.getId()).orElseThrow();
        r1.setStatus(RefundStatus.APPROVED);
        r1.setDecidedBy(staff2Id);
        refundRepository.save(r1);
        r2.setStatus(RefundStatus.REJECTED);
        r2.setDecidedBy(staff2Id);
        assertThatThrownBy(() -> refundRepository.save(r2)).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void checkAndUniqueConstraintsRejectInvalidAmountsSelfApprovalReceiptMismatchAndDuplicates() {
        Payment paid = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.RAZORPAY).providerPaymentId("pay_rzp_123")
                .amountPaise(32000L).status(PaymentStatus.PAID)
                .paidAt(OffsetDateTime.now(ZoneOffset.UTC)).idempotencyKey("chk-pay-1").build());

        // Duplicate (session_id, idempotency_key)
        assertDataIntegrityViolation(() -> paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.RAZORPAY).amountPaise(32000L)
                .status(PaymentStatus.FAILED).idempotencyKey("chk-pay-1").build()));

        // Duplicate (provider, provider_payment_id)
        assertDataIntegrityViolation(() -> paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.RAZORPAY).providerPaymentId("pay_rzp_123")
                .amountPaise(32000L).status(PaymentStatus.FAILED).idempotencyKey("chk-pay-2").build()));

        // amount_paise <= 0 rejected
        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO payment (id, tenant_id, venue_id, session_id, provider, amount_paise, status, idempotency_key)
                VALUES (?, ?, ?, ?, 'FAKE', 0, 'FAILED', 'zero-pay')
                """, UUID.randomUUID(), tenantId, venueId, sessionId));

        // refunded_paise > amount_paise rejected
        assertDataIntegrityViolation(() -> jdbcTemplate.update(
                "UPDATE payment SET refunded_paise = 99999 WHERE id = ?", paid.getId()));

        // Refund self-approval blocked by DB CHECK constraint (decided_by <> requested_by)
        assertDataIntegrityViolation(() -> refundRepository.save(Refund.builder()
                .tenantId(tenantId).venueId(venueId).paymentId(paid.getId())
                .amountPaise(5000L).reason("Duplicate payment").status(RefundStatus.APPROVED)
                .requestedBy(staff1Id).decidedBy(staff1Id).idempotencyKey("self-app-1").build()));

        // Receipt kind / FK mismatch rejected
        assertDataIntegrityViolation(() -> receiptRepository.save(Receipt.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .receiptNo("R-TEST-001").kind(ReceiptKind.PAYMENT)
                .paymentId(null).objectKey("receipts/bad.pdf").build()));

        // Duplicate webhook (provider, provider_event_id) rejected
        webhookEventRepository.save(WebhookEvent.builder()
                .provider(PaymentProviderType.RAZORPAY).providerEventId("evt_001")
                .eventType("payment.captured").outcome(WebhookOutcome.APPLIED).build());
        assertDataIntegrityViolation(() -> webhookEventRepository.save(WebhookEvent.builder()
                .provider(PaymentProviderType.RAZORPAY).providerEventId("evt_001")
                .eventType("payment.captured").outcome(WebhookOutcome.IGNORED).build()));

        // Duplicate department_ticket (order_id, department) rejected
        departmentTicketRepository.save(DepartmentTicket.builder()
                .tenantId(tenantId).venueId(venueId).orderId(orderId)
                .department("BAR").status(TicketStatus.NEW).resourceName("Table 10").build());
        assertDataIntegrityViolation(() -> departmentTicketRepository.save(DepartmentTicket.builder()
                .tenantId(tenantId).venueId(venueId).orderId(orderId)
                .department("BAR").status(TicketStatus.NEW).resourceName("Table 10").build()));

        // Duplicate notification source_event_id rejected
        notificationRepository.save(Notification.builder()
                .tenantId(tenantId).venueId(venueId).audience("STAFF_ALL")
                .kind(NotificationKind.NEW_ORDER).refId(orderId)
                .text("New order at Table 10").sourceEventId("evt_notif_1").build());
        assertDataIntegrityViolation(() -> notificationRepository.save(Notification.builder()
                .tenantId(tenantId).venueId(venueId).audience("STAFF_ALL")
                .kind(NotificationKind.NEW_ORDER).refId(orderId)
                .text("Duplicate").sourceEventId("evt_notif_1").build()));

        // Duplicate reconciliation_run (tenant_id, run_date) rejected
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        reconciliationRunRepository.save(ReconciliationRun.builder()
                .tenantId(tenantId).runDate(today).status(ReconciliationStatus.OK).build());
        assertDataIntegrityViolation(() -> reconciliationRunRepository.save(ReconciliationRun.builder()
                .tenantId(tenantId).runDate(today).status(ReconciliationStatus.OK).build()),
                "23505", "uq_reconciliation_tenant_date");

        // location_setting refund_window_days > 90 rejected by PostgreSQL CHECK constraint
assertDataIntegrityViolation(() -> jdbcTemplate.update("""
        INSERT INTO location_setting (tenant_id, location_id, refund_window_days)
        VALUES (?, ?, ?)
        """, tenantId, venueId, 91));
        // stock_level negative quantity rejected by PostgreSQL CHECK constraint
        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO stock_level (tenant_id, menu_item_id, quantity)
                VALUES (?, ?, ?)
                """, tenantId, menuItemId, -1));
    }

    @Test
    void foreignKeyViolationsAreRejectedAcrossSprint3Tables() {
        UUID unknownId = UUID.randomUUID();
        assertDataIntegrityViolation(() -> paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(unknownId)
                .provider(PaymentProviderType.FAKE).amountPaise(1000L)
                .status(PaymentStatus.CREATED).idempotencyKey("fk-pay").build()));

        assertDataIntegrityViolation(() -> departmentTicketRepository.save(DepartmentTicket.builder()
                .tenantId(tenantId).venueId(venueId).orderId(unknownId)
                .department("KITCHEN").status(TicketStatus.NEW).resourceName("Table 10").build()));

        assertDataIntegrityViolation(() -> refundRepository.save(Refund.builder()
                .tenantId(tenantId).venueId(venueId).paymentId(unknownId)
                .amountPaise(1000L).reason("Bad FK").requestedBy(staff1Id).idempotencyKey("fk-ref").build()));
    }

    @Test
    void compositeTenantAndLocationForeignKeysRejectMismatchedParents() {
        Tenant otherTenant = tenantRepository.save(Tenant.builder()
                .name("Other Tenant " + UUID.randomUUID()).status("ACTIVE").branding("{}").build());
        Organisation otherOrg = organisationRepository.save(Organisation.builder()
                .tenantId(otherTenant.getId()).name("Other Org").status("ACTIVE").build());
        Location otherVenue = locationRepository.save(Location.builder()
                .tenantId(otherTenant.getId()).organisationId(otherOrg.getId()).name("Other Venue")
                .timezone("Asia/Kolkata").currency("INR").config("{}").build());

        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO customer_order
                    (id, tenant_id, venue_id, session_id, status, total_paise, idempotency_key)
                VALUES (?, ?, ?, ?, 'PLACED', 1000, ?)
                """, UUID.randomUUID(), tenantId, otherVenue.getId(), sessionId, "cross-tenant-order"));

        Location secondVenue = locationRepository.save(Location.builder()
                .tenantId(tenantId).organisationId(
                        organisationRepository.findByTenantIdAndName(tenantId, "S3 Org").orElseThrow().getId())
                .name("Second Venue").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        MenuItem secondVenueItem = menuItemRepository.save(MenuItem.builder()
                .tenantId(tenantId).venueId(secondVenue.getId()).name("Second Venue Item")
                .pricePaise(1000L).currency("INR").category("Test").department("KITCHEN")
                .dietaryTags(List.of()).available(true).sortOrder(1).build());
        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO customer_session
                    (id, tenant_id, venue_id, resource_id, mobile_hash, state, last_activity_at, expires_at)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', NOW(), NOW() + interval '1 hour')
                """, UUID.randomUUID(), tenantId, secondVenue.getId(), resourceId,
                "cross-location-" + UUID.randomUUID().toString().replace("-", "")));
        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO order_item
                    (id, tenant_id, order_id, menu_item_id, name_snapshot, unit_price_paise, quantity, line_total_paise)
                VALUES (?, ?, ?, ?, 'Mismatched item', 1000, 1, 1000)
                """, UUID.randomUUID(), tenantId, orderId, secondVenueItem.getId()));
        jdbcTemplate.update("""
                INSERT INTO order_item
                    (id, tenant_id, order_id, menu_item_id, name_snapshot, unit_price_paise, quantity, line_total_paise)
                VALUES (?, ?, ?, ?, 'Valid item', 1000, 1, 1000)
                """, UUID.randomUUID(), tenantId, orderId, menuItemId);
        assertDataIntegrityViolation(() -> jdbcTemplate.update(
                "UPDATE menu_item SET venue_id = ? WHERE id = ?", secondVenue.getId(), menuItemId));
    }

    @Test
    void orderStatusConstraintAcceptsPreparingAndRejectsLegacyStatus() {
        assertThatCode(() -> jdbcTemplate.update("""
                INSERT INTO customer_order
                    (id, tenant_id, venue_id, session_id, status, total_paise, idempotency_key)
                VALUES (?, ?, ?, ?, 'PREPARING', 1000, ?)
                """, UUID.randomUUID(), tenantId, venueId, sessionId, "valid-preparing-status"))
                .doesNotThrowAnyException();

        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO customer_order
                    (id, tenant_id, venue_id, session_id, status, total_paise, idempotency_key)
                VALUES (?, ?, ?, ?, 'IN_PREPARATION', 1000, ?)
                """, UUID.randomUUID(), tenantId, venueId, sessionId, "invalid-legacy-status"));
    }

    @Test
    void nestedSpacesMustRemainWithinTheirTenantAndLocation() {
        UUID secondVenueId = locationRepository.save(Location.builder()
                .tenantId(tenantId)
                .organisationId(organisationRepository.findByTenantIdAndName(tenantId, "S3 Org").orElseThrow().getId())
                .name("Nested Space Venue")
                .timezone("Asia/Kolkata")
                .currency("INR")
                .config("{}")
                .build()).getId();
        UUID parentSpaceId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO space (id, tenant_id, location_id, space_type, name)
                VALUES (?, ?, ?, 'BUILDING', 'Main Building')
                """, parentSpaceId, tenantId, venueId);

        assertDataIntegrityViolation(() -> jdbcTemplate.update("""
                INSERT INTO space (id, tenant_id, location_id, parent_space_id, space_type, name)
                VALUES (?, ?, ?, ?, 'FLOOR', 'Mismatched Floor')
                """, UUID.randomUUID(), tenantId, secondVenueId, parentSpaceId));

        UUID childSpaceId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO space (id, tenant_id, location_id, parent_space_id, space_type, name)
                VALUES (?, ?, ?, ?, 'FLOOR', 'Valid Floor')
                """, childSpaceId, tenantId, venueId, parentSpaceId);
        assertDataIntegrityViolation(() -> jdbcTemplate.update(
                "UPDATE space SET location_id = ? WHERE id = ?", secondVenueId, parentSpaceId));
    }

    @Test
    void refundRequestsEnforcePaidStateWindowAmountAndTransactionRollback() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Payment paid = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(32000L)
                .status(PaymentStatus.PAID).paidAt(now).idempotencyKey("refund-service-pay").build());

        Refund requested = refundRequestService.requestRefund(
                tenantId, venueId, paid.getId(), 12000L, "Incorrect item", staff1Id, "refund-service-1");
        assertThat(requested.getStatus()).isEqualTo(RefundStatus.REQUESTED);
        assertThat(refundRequestService.requestRefund(
                tenantId, venueId, paid.getId(), 12000L, "Incorrect item", staff1Id, "refund-service-1").getId())
                .isEqualTo(requested.getId());

        assertThatThrownBy(() -> refundRequestService.requestRefund(
                tenantId, venueId, paid.getId(), 21000L, "Excess", staff1Id, "refund-service-excess"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds");

        Payment expired = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(10000L)
                .status(PaymentStatus.PAID).paidAt(now.minusDays(8)).idempotencyKey("refund-service-expired").build());
        assertThatThrownBy(() -> refundRequestService.requestRefund(
                tenantId, venueId, expired.getId(), 1000L, "Expired", staff1Id, "refund-service-expired-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("window");

        assertThatCode(() -> transactionTemplate.execute(status -> {
            refundRequestService.requestRefund(
                    tenantId, venueId, paid.getId(), 1000L, "Rollback", staff1Id, "refund-service-rollback");
            status.setRollbackOnly();
            return null;
        })).doesNotThrowAnyException();
        assertThat(refundRepository.findByTenantIdAndIdempotencyKey(tenantId, "refund-service-rollback")).isEmpty();
    }

    @Test
    void concurrentRefundRequestsCannotExceedPaidAmount() throws Exception {
        Payment paid = paymentRepository.save(Payment.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(sessionId)
                .provider(PaymentProviderType.FAKE).amountPaise(32000L)
                .status(PaymentStatus.PAID).paidAt(OffsetDateTime.now(ZoneOffset.UTC))
                .idempotencyKey("refund-concurrency-pay").build());
        int requestCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> requests = new ArrayList<>();
            for (int i = 0; i < requestCount; i++) {
                final int requestNumber = i;
                requests.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start concurrent refund requests");
                    }
                    try {
                        transactionTemplate.executeWithoutResult(status -> refundRequestService.requestRefund(
                                tenantId, venueId, paid.getId(), 20000L, "Concurrent", staff1Id,
                                "refund-concurrent-" + requestNumber));
                        return true;
                    } catch (IllegalArgumentException ex) {
                        return false;
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Boolean> results = new ArrayList<>();
            for (Future<Boolean> request : requests) {
                results.add(request.get(20, TimeUnit.SECONDS));
            }
            assertThat(results).containsExactlyInAnyOrder(true, false);
            assertThat(refundRepository.sumReservedRefundPaiseByTenantIdAndPaymentId(tenantId, paid.getId()))
                    .isEqualTo(20000L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void receiptCounterIsAtomicAcrossTransactionsAndRollsBackWithItsTransaction() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        transactionTemplate.execute(status -> {
            receiptCounterRepository.incrementAndGetNextSeq(tenantId, venueId, today);
            status.setRollbackOnly();
            return null;
        });
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM receipt_counter WHERE tenant_id = ? AND venue_id = ? AND day = ?
                """, Integer.class, tenantId, venueId, today)).isZero();
        assertThat(receiptCounterRepository.incrementAndGetNextSeq(tenantId, venueId, today)).isEqualTo(1);

        int requestCount = 24;
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch ready = new CountDownLatch(8);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> sequences = new ArrayList<>();
            for (int i = 0; i < requestCount; i++) {
                sequences.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to start receipt counter requests");
                    }
                    return transactionTemplate.execute(status ->
                            receiptCounterRepository.incrementAndGetNextSeq(tenantId, venueId, today));
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Integer> actual = new ArrayList<>();
            for (Future<Integer> sequence : sequences) {
                actual.add(sequence.get(20, TimeUnit.SECONDS));
            }
            assertThat(actual).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(2, requestCount + 1)
                    .boxed().toList());
            assertThat(jdbcTemplate.queryForObject("""
                    SELECT last_seq FROM receipt_counter WHERE tenant_id = ? AND venue_id = ? AND day = ?
                    """, Integer.class, tenantId, venueId, today)).isEqualTo(requestCount + 1);
        } finally {
            executor.shutdownNow();
        }
    }

    private void assertDataIntegrityViolation(Runnable databaseOperation) {
        assertDataIntegrityViolation(databaseOperation, null, null);
    }

    private void assertDataIntegrityViolation(
            Runnable databaseOperation, String expectedSqlState, String expectedConstraintName) {
        Throwable failure = catchThrowable(
                () -> transactionTemplate.executeWithoutResult(status -> databaseOperation.run()));

        assertThat(failure)
                .isInstanceOfAny(DataIntegrityViolationException.class, TransactionSystemException.class);
        assertThat(hasIntegritySqlState(failure))
                .as("the exception cause chain should contain a PostgreSQL integrity-constraint SQLSTATE")
                .isTrue();
        if (expectedConstraintName != null) {
            assertThat(hasConstraintViolation(failure, expectedSqlState, expectedConstraintName))
                    .as("the exception cause chain should identify SQLSTATE %s for constraint %s",
                            expectedSqlState, expectedConstraintName)
                    .isTrue();
        }
    }

    private boolean hasIntegritySqlState(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                for (SQLException nested = sqlException; nested != null; nested = nested.getNextException()) {
                    if (nested.getSQLState() != null && nested.getSQLState().startsWith("23")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean hasConstraintViolation(
            Throwable failure, String expectedSqlState, String expectedConstraintName) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                for (SQLException nested = sqlException; nested != null; nested = nested.getNextException()) {
                    if (nested instanceof PSQLException postgresException
                            && expectedSqlState.equals(nested.getSQLState())
                            && postgresException.getServerErrorMessage() != null
                            && expectedConstraintName.equals(postgresException.getServerErrorMessage().getConstraint())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
