package com.venuenexus.db;

import com.venuenexus.ai.entity.AiSuggestion;
import com.venuenexus.ai.entity.AiSuggestionFeature;
import com.venuenexus.ai.repository.AiSuggestionRepository;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.security.SensitiveDataCryptoService;
import com.venuenexus.dev.DemoSprint3SeedService;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.notification.entity.Notification;
import com.venuenexus.notification.entity.NotificationKind;
import com.venuenexus.notification.entity.NotificationRead;
import com.venuenexus.notification.entity.NotificationReadId;
import com.venuenexus.notification.repository.NotificationReadRepository;
import com.venuenexus.notification.repository.NotificationRepository;
import com.venuenexus.ops.entity.ReconciliationRun;
import com.venuenexus.ops.entity.ReconciliationStatus;
import com.venuenexus.ops.repository.ReconciliationRunRepository;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderActorType;
import com.venuenexus.order.entity.OrderItem;
import com.venuenexus.order.entity.OrderStatus;
import com.venuenexus.order.entity.OrderStatusHistory;
import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.order.repository.OrderStatusHistoryRepository;
import com.venuenexus.payment.entity.Payment;
import com.venuenexus.payment.entity.PaymentOrderLink;
import com.venuenexus.payment.entity.PaymentOrderLinkId;
import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.PaymentStatus;
import com.venuenexus.payment.repository.PaymentOrderLinkRepository;
import com.venuenexus.payment.repository.PaymentRepository;
import com.venuenexus.receipt.entity.Receipt;
import com.venuenexus.receipt.entity.ReceiptKind;
import com.venuenexus.receipt.repository.ReceiptCounterRepository;
import com.venuenexus.receipt.repository.ReceiptRepository;
import com.venuenexus.refund.entity.Refund;
import com.venuenexus.refund.entity.RefundStatus;
import com.venuenexus.refund.repository.RefundRepository;
import com.venuenexus.resource.entity.Resource;
import com.venuenexus.resource.repository.ResourceRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.settings.entity.FeatureFlag;
import com.venuenexus.settings.entity.FeatureFlagId;
import com.venuenexus.settings.entity.LocationSetting;
import com.venuenexus.settings.entity.LocationSettingId;
import com.venuenexus.settings.entity.OrderCutoffRule;
import com.venuenexus.settings.repository.FeatureFlagRepository;
import com.venuenexus.settings.repository.LocationSettingRepository;
import com.venuenexus.stock.entity.StockLevel;
import com.venuenexus.stock.entity.StockLevelId;
import com.venuenexus.stock.repository.StockLevelRepository;
import com.venuenexus.support.AbstractPostgresIntegrationTest;
import com.venuenexus.ticket.entity.DepartmentTicket;
import com.venuenexus.ticket.entity.StaffDepartment;
import com.venuenexus.ticket.entity.StaffDepartmentId;
import com.venuenexus.ticket.entity.TicketItem;
import com.venuenexus.ticket.entity.TicketStatus;
import com.venuenexus.ticket.repository.DepartmentTicketRepository;
import com.venuenexus.ticket.repository.StaffDepartmentRepository;
import com.venuenexus.ticket.repository.TicketItemRepository;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Organisation;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import com.venuenexus.venue.repository.OrganisationRepository;
import com.venuenexus.venue.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class Sprint3EntitiesRepositoriesAndSeedIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private SensitiveDataCryptoService cryptoService;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private OrganisationRepository organisationRepository;
    @Autowired private LocationRepository locationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private CustomerSessionRepository customerSessionRepository;
    @Autowired private CustomerOrderRepository customerOrderRepository;
    @Autowired private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Autowired private DepartmentTicketRepository departmentTicketRepository;
    @Autowired private TicketItemRepository ticketItemRepository;
    @Autowired private StaffDepartmentRepository staffDepartmentRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentOrderLinkRepository paymentOrderLinkRepository;
    @Autowired private RefundRepository refundRepository;
    @Autowired private ReceiptCounterRepository receiptCounterRepository;
    @Autowired private ReceiptRepository receiptRepository;
    @Autowired private ReconciliationRunRepository reconciliationRunRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationReadRepository notificationReadRepository;
    @Autowired private LocationSettingRepository locationSettingRepository;
    @Autowired private FeatureFlagRepository featureFlagRepository;
    @Autowired private AiSuggestionRepository aiSuggestionRepository;
    @Autowired private StockLevelRepository stockLevelRepository;
    @Autowired private DemoSprint3SeedService demoSprint3SeedService;

    private UUID tenantA;
    private UUID tenantB;
    private UUID venueA;
    private UUID resourceA;
    private UUID staffA;
    private UUID managerA;
    private UUID menuItemA;
    private UUID sessionA;

    @BeforeEach
    void cleanAndInit() {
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

        tenantA = tenantRepository.save(Tenant.builder().name("S3 Repo Tenant A").status("ACTIVE").branding("{}").build()).getId();
        tenantB = tenantRepository.save(Tenant.builder().name("S3 Repo Tenant B").status("ACTIVE").branding("{}").build()).getId();

        Organisation orgA = organisationRepository.save(Organisation.builder().tenantId(tenantA).name("Org A").status("ACTIVE").build());
        venueA = locationRepository.save(Location.builder().tenantId(tenantA).organisationId(orgA.getId()).name("Venue A").timezone("Asia/Kolkata").currency("INR").config("{}").build()).getId();
        resourceA = resourceRepository.save(Resource.builder()
                .tenantId(tenantA).locationId(venueA).resourceCode("T1").displayName("Table 1")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build()).getId();

        staffA = appUserRepository.save(AppUser.builder()
                .tenantId(tenantA).organisationId(orgA.getId()).locationId(venueA)
                .email("staff@tenanta.local").passwordHash("$2a$10$hash").displayName("Staff A")
                .role("STAFF").status("ACTIVE").available(true).build()).getId();
        managerA = appUserRepository.save(AppUser.builder()
                .tenantId(tenantA).organisationId(orgA.getId()).locationId(venueA)
                .email("mgr@tenanta.local").passwordHash("$2a$10$hash").displayName("Manager A")
                .role("VENUE_MANAGER").status("ACTIVE").available(true).build()).getId();

        menuItemA = menuItemRepository.save(MenuItem.builder()
                .tenantId(tenantA).venueId(venueA).name("Masala Dosa")
                .pricePaise(24000L).currency("INR").category("Snacks").department("KITCHEN")
                .dietaryTags(List.of("VEG")).available(true).sortOrder(1).build()).getId();

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        sessionA = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA).resourceId(resourceA)
                .mobileHash(cryptoService.hashMobile("+919876540000")).state(SessionState.ACTIVE)
                .activatedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build()).getId();
    }

    @Test
    @Transactional
    void endToEndSprint3RepositoriesEnforceTenantIsolationAndAtomicOperations() {
        // Order + OrderStatusHistory + Ticket + TicketItem + StaffDepartment
        CustomerOrder order = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(sessionA)
                .orderNumber("A-0042").status(OrderStatus.ACCEPTED)
                .totalPaise(48000L).currency("INR").idempotencyKey("e2e-ord-1").build());
        OrderItem orderItem = OrderItem.builder()
                .tenantId(tenantA).orderId(order.getId()).menuItemId(menuItemA)
                .nameSnapshot("Masala Dosa").unitPricePaise(24000L).quantity(2)
                .lineTotalPaise(48000L).departmentSnapshot("KITCHEN").build();
        order.getItems().add(orderItem);
        order = customerOrderRepository.save(order);

        orderStatusHistoryRepository.save(OrderStatusHistory.builder()
                .tenantId(tenantA).orderId(order.getId())
                .fromStatus(OrderStatus.PLACED).toStatus(OrderStatus.ACCEPTED)
                .actorType(OrderActorType.STAFF).actorId(staffA).build());

        DepartmentTicket ticket = departmentTicketRepository.save(DepartmentTicket.builder()
                .tenantId(tenantA).venueId(venueA).orderId(order.getId())
                .department("KITCHEN").status(TicketStatus.NEW).resourceName("Table 1").build());
        ticketItemRepository.save(TicketItem.builder()
                .tenantId(tenantA).ticketId(ticket.getId()).orderItemId(order.getItems().get(0).getId()).build());
        staffDepartmentRepository.save(StaffDepartment.builder()
                .id(new StaffDepartmentId(tenantA, staffA, "KITCHEN")).build());

        // Payment + PaymentOrderLink + Refund + ReceiptCounter + Receipt
        Payment payment = paymentRepository.save(Payment.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(sessionA)
                .provider(PaymentProviderType.FAKE).amountPaise(48000L)
                .status(PaymentStatus.PAID).paidAt(OffsetDateTime.now(ZoneOffset.UTC))
                .idempotencyKey("e2e-pay-1").build());
        paymentOrderLinkRepository.save(PaymentOrderLink.builder()
                .id(new PaymentOrderLinkId(payment.getId(), order.getId()))
                .tenantId(tenantA).amountPaise(48000L).build());

        assertThat(paymentOrderLinkRepository.existsByTenantIdAndOrderIdAndPaymentStatus(tenantA, order.getId(), PaymentStatus.PAID)).isTrue();
        assertThat(paymentOrderLinkRepository.existsByTenantIdAndOrderIdAndPaymentStatus(tenantB, order.getId(), PaymentStatus.PAID)).isFalse();
        assertThat(paymentRepository.sumPaidPaiseByTenantIdAndSessionId(tenantA, sessionA)).isEqualTo(48000L);
        assertThat(paymentRepository.sumPaidPaiseByTenantIdAndSessionId(tenantB, sessionA)).isZero();

        Refund refund = refundRepository.save(Refund.builder()
                .tenantId(tenantA).venueId(venueA).paymentId(payment.getId())
                .amountPaise(10000L).reason("Quality").status(RefundStatus.APPROVED)
                .requestedBy(staffA).decidedBy(managerA).idempotencyKey("e2e-ref-1").build());
        assertThat(refundRepository.sumReservedRefundPaiseByTenantIdAndPaymentId(tenantA, payment.getId())).isEqualTo(10000L);
        assertThat(refundRepository.sumReservedRefundPaiseByTenantIdAndPaymentId(tenantB, payment.getId())).isZero();

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        int seq1 = receiptCounterRepository.incrementAndGetNextSeq(tenantA, venueA, today);
        int seq2 = receiptCounterRepository.incrementAndGetNextSeq(tenantA, venueA, today);
        assertThat(seq1).isEqualTo(1);
        assertThat(seq2).isEqualTo(2);

        Receipt receipt = receiptRepository.save(Receipt.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(sessionA).paymentId(payment.getId())
                .receiptNo("R-VEN01-20261216-0001").kind(ReceiptKind.PAYMENT)
                .objectKey("receipts/" + tenantA + "/" + venueA + "/r1.pdf").build());

        // Reconciliation + Notification + NotificationRead + Settings + Flags + AI + Stock
        ReconciliationRun recon = reconciliationRunRepository.save(ReconciliationRun.builder()
                .tenantId(tenantA).runDate(today).status(ReconciliationStatus.OK)
                .checkedCount(1).mismatchCount(0).build());
        Notification notif = notificationRepository.save(Notification.builder()
                .tenantId(tenantA).venueId(venueA).audience("DEPARTMENT:KITCHEN")
                .kind(NotificationKind.NEW_ORDER).refId(order.getId())
                .text("Order A-0042 for Table 1").sourceEventId("evt-e2e-1").build());
        notificationReadRepository.save(NotificationRead.builder()
                .id(new NotificationReadId(notif.getId(), staffA)).tenantId(tenantA).build());

        LocationSetting setting = locationSettingRepository.save(LocationSetting.builder()
                .id(new LocationSettingId(tenantA, venueA)).build());
        FeatureFlag flag = featureFlagRepository.save(FeatureFlag.builder()
                .id(new FeatureFlagId(tenantA, venueA, "ai.routing")).enabled(false).build());
        AiSuggestion suggestion = aiSuggestionRepository.save(AiSuggestion.builder()
                .tenantId(tenantA).venueId(venueA).feature(AiSuggestionFeature.ROUTING)
                .subjectId(order.getId()).suggestion("{\"priority\":\"normal\"}").build());

        stockLevelRepository.save(StockLevel.builder()
                .id(new StockLevelId(tenantA, menuItemA)).quantity(5).build());
        assertThat(stockLevelRepository.decrementIfAvailable(tenantA, menuItemA, 3)).isEqualTo(1);
        assertThat(stockLevelRepository.decrementIfAvailable(tenantA, menuItemA, 3)).isZero();
        assertThat(stockLevelRepository.decrementIfAvailable(tenantB, menuItemA, 1)).isZero();

        // Tenant B isolation assertions across every repository
        assertThat(orderStatusHistoryRepository.findByTenantIdAndOrderIdOrderByCreatedAtAsc(tenantB, order.getId())).isEmpty();
        assertThat(departmentTicketRepository.findByTenantIdAndId(tenantB, ticket.getId())).isEmpty();
        assertThat(ticketItemRepository.findByTenantIdAndTicketId(tenantB, ticket.getId())).isEmpty();
        assertThat(staffDepartmentRepository.findByTenantIdAndIdUserId(tenantB, staffA)).isEmpty();
        assertThat(paymentRepository.findByTenantIdAndId(tenantB, payment.getId())).isEmpty();
        assertThat(paymentOrderLinkRepository.findByTenantIdAndIdPaymentId(tenantB, payment.getId())).isEmpty();
        assertThat(refundRepository.findByTenantIdAndId(tenantB, refund.getId())).isEmpty();
        assertThat(receiptRepository.findByTenantIdAndId(tenantB, receipt.getId())).isEmpty();
        assertThat(reconciliationRunRepository.findByTenantIdAndId(tenantB, recon.getId())).isEmpty();
        assertThat(notificationRepository.findByTenantIdAndId(tenantB, notif.getId())).isEmpty();
        assertThat(notificationReadRepository.findByTenantIdAndIdUserId(tenantB, staffA)).isEmpty();
        assertThat(locationSettingRepository.findByTenantIdAndId(tenantB, setting.getId())).isEmpty();
        assertThat(featureFlagRepository.findByTenantIdAndId(tenantB, flag.getId())).isEmpty();
        assertThat(aiSuggestionRepository.findByTenantIdAndId(tenantB, suggestion.getId())).isEmpty();
        assertThat(stockLevelRepository.findByTenantIdAndIdMenuItemId(tenantB, menuItemA)).isEmpty();
    }

    @Test
    void sprint3SeedDataLoadsDepartmentsStaffSettingsAndFlagsIdempotentlyForBothDemoTenants() {
        int firstCount = demoSprint3SeedService.seedIfMissing();
        assertThat(firstCount).isGreaterThanOrEqualTo(14); // 2 tenants * (3 staff_dept + 1 setting + 3 flags) = 14

        Tenant aroma = tenantRepository.findByName("Café Aroma Hospitality").orElseThrow();
        Tenant spice = tenantRepository.findByName("Spice Courtyard Kitchens").orElseThrow();

        for (Tenant t : List.of(aroma, spice)) {
            List<Department> depts = departmentRepository.findAllByTenantId(t.getId(), org.springframework.data.domain.PageRequest.of(0, 20)).getContent();
            assertThat(depts).extracting(Department::getName).contains("KITCHEN", "BAR", "DESSERTS");

            List<StaffDepartment> staffDepts = staffDepartmentRepository.findAllByTenantId(t.getId(), org.springframework.data.domain.PageRequest.of(0, 20)).getContent();
            assertThat(staffDepts).hasSize(3);

            Location venue = locationRepository.findAllByTenantId(t.getId(), org.springframework.data.domain.PageRequest.of(0, 10)).getContent().get(0);
            LocationSetting setting = locationSettingRepository.findByTenantIdAndIdLocationId(t.getId(), venue.getId()).orElseThrow();
            assertThat(setting.getOrderCutoffRule()).isEqualTo(OrderCutoffRule.UNTIL_ACCEPTED);

            List<FeatureFlag> flags = featureFlagRepository.findByTenantIdAndIdLocationId(t.getId(), venue.getId());
            assertThat(flags).hasSize(3).allMatch(f -> !f.isEnabled());
        }

        // Modify a setting and confirm second seed run inserts 0 rows and preserves custom setting
        Location aromaVenue = locationRepository.findAllByTenantId(aroma.getId(), org.springframework.data.domain.PageRequest.of(0, 10)).getContent().get(0);
        LocationSetting aromaSetting = locationSettingRepository.findByTenantIdAndIdLocationId(aroma.getId(), aromaVenue.getId()).orElseThrow();
        aromaSetting.setOfflineSettlementEnabled(true);
        locationSettingRepository.save(aromaSetting);

        int secondCount = demoSprint3SeedService.seedIfMissing();
        assertThat(secondCount).isZero();

        LocationSetting afterSecond = locationSettingRepository.findByTenantIdAndIdLocationId(aroma.getId(), aromaVenue.getId()).orElseThrow();
        assertThat(afterSecond.isOfflineSettlementEnabled()).isTrue();
    }
}
