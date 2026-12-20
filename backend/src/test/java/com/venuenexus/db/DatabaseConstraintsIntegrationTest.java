package com.venuenexus.db;

import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.cart.entity.ServerSideCart;
import com.venuenexus.cart.repository.CartItemRepository;
import com.venuenexus.cart.repository.ServerSideCartRepository;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.security.SensitiveDataCryptoService;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderItem;
import com.venuenexus.order.entity.OrderStatus;
import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.order.repository.OrderItemRepository;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.otp.entity.OtpChallengeStatus;
import com.venuenexus.otp.repository.OtpChallengeRepository;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import com.venuenexus.resource.entity.Resource;
import com.venuenexus.resource.repository.QrCredentialRepository;
import com.venuenexus.resource.repository.ResourceRepository;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.session.entity.SessionEndReason;
import com.venuenexus.session.entity.SessionState;
import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.support.AbstractPostgresIntegrationTest;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Organisation;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.LocationRepository;
import com.venuenexus.venue.repository.OrganisationRepository;
import com.venuenexus.venue.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DatabaseConstraintsIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private SensitiveDataCryptoService cryptoService;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private OrganisationRepository organisationRepository;
    @Autowired private LocationRepository locationRepository;
    @Autowired private ResourceRepository resourceRepository;
    @Autowired private QrCredentialRepository qrCredentialRepository;
    @Autowired private OtpChallengeRepository otpChallengeRepository;
    @Autowired private CustomerSessionRepository customerSessionRepository;
    @Autowired private MenuItemRepository menuItemRepository;
    @Autowired private ServerSideCartRepository serverSideCartRepository;
    @Autowired private CartItemRepository cartItemRepository;
    @Autowired private CustomerOrderRepository customerOrderRepository;
    @Autowired private OrderItemRepository orderItemRepository;

    private UUID tenantA;
    private UUID tenantB;
    private UUID venueA;
    private UUID venueA2;
    private UUID venueB;
    private UUID resourceA;
    private UUID resourceA2;
    private UUID resourceB;
    private UUID menuItemA;

    @BeforeEach
    void setUpFixtures() {
        jdbcTemplate.execute("DELETE FROM order_item");
        jdbcTemplate.execute("DELETE FROM customer_order");
        jdbcTemplate.execute("DELETE FROM cart_item");
        jdbcTemplate.execute("DELETE FROM server_side_cart");
        jdbcTemplate.execute("DELETE FROM menu_item");
        jdbcTemplate.execute("DELETE FROM customer_session");
        jdbcTemplate.execute("DELETE FROM otp_challenge");
        jdbcTemplate.execute("DELETE FROM qr_credential");
        jdbcTemplate.execute("DELETE FROM resource");
        jdbcTemplate.execute("DELETE FROM location");
        jdbcTemplate.execute("DELETE FROM organisation");
        jdbcTemplate.execute("DELETE FROM tenant");

        Tenant tA = tenantRepository.save(Tenant.builder().name("Tenant A").status("ACTIVE").branding("{}").build());
        Tenant tB = tenantRepository.save(Tenant.builder().name("Tenant B").status("ACTIVE").branding("{}").build());
        tenantA = tA.getId();
        tenantB = tB.getId();

        Organisation orgA = organisationRepository.save(Organisation.builder().tenantId(tenantA).name("Org A").status("ACTIVE").build());
        Organisation orgB = organisationRepository.save(Organisation.builder().tenantId(tenantB).name("Org B").status("ACTIVE").build());

        Location locA = locationRepository.save(Location.builder().tenantId(tenantA).organisationId(orgA.getId()).name("Venue A1").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        Location locA2 = locationRepository.save(Location.builder().tenantId(tenantA).organisationId(orgA.getId()).name("Venue A2").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        Location locB = locationRepository.save(Location.builder().tenantId(tenantB).organisationId(orgB.getId()).name("Venue B1").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        venueA = locA.getId();
        venueA2 = locA2.getId();
        venueB = locB.getId();

        Resource resA = resourceRepository.save(Resource.builder()
                .tenantId(tenantA).locationId(venueA).resourceCode("T1").displayName("Table 1")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build());
        Resource resA2 = resourceRepository.save(Resource.builder()
                .tenantId(tenantA).locationId(venueA2).resourceCode("T1").displayName("Table 1")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build());
        Resource resB = resourceRepository.save(Resource.builder()
                .tenantId(tenantB).locationId(venueB).resourceCode("T1").displayName("Table 1")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build());
        resourceA = resA.getId();
        resourceA2 = resA2.getId();
        resourceB = resB.getId();

        MenuItem itemA = menuItemRepository.save(MenuItem.builder()
                .tenantId(tenantA).venueId(venueA).name("Filter Kaapi").description("South Indian coffee")
                .pricePaise(16000L).currency("INR").category("Beverages").department("BAR")
                .dietaryTags(List.of("VEG", "GLUTEN_FREE")).available(true).sortOrder(1).build());
        menuItemA = itemA.getId();
    }

    @Test
    void duplicateQrTokenHashIsRejected() {
        String hash = cryptoService.sha256Hex("raw-qr-token-1");
        qrCredentialRepository.save(QrCredential.builder()
                .tenantId(tenantA).resourceId(resourceA).tokenHash(hash)
                .version(1).status(QrCredentialStatus.ACTIVE).build());

        assertThatThrownBy(() -> qrCredentialRepository.save(QrCredential.builder()
                .tenantId(tenantB).resourceId(resourceB).tokenHash(hash)
                .version(1).status(QrCredentialStatus.ACTIVE).build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invalidNegativePricesAreRejectedByDatabaseCheckConstraints() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO menu_item (id, tenant_id, venue_id, name, price_paise, category, department) VALUES (?, ?, ?, 'Bad Price', -100, 'Snacks', 'KITCHEN')",
                UUID.randomUUID(), tenantA, venueA))
                .isInstanceOf(DataIntegrityViolationException.class);

        CustomerSession session = createActiveSession(tenantA, venueA, resourceA, "+919876543210");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO server_side_cart (id, tenant_id, venue_id, session_id, subtotal_paise) VALUES (?, ?, ?, ?, -1)",
                UUID.randomUUID(), tenantA, venueA, session.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO customer_order (id, tenant_id, venue_id, session_id, total_paise, idempotency_key) VALUES (?, ?, ?, ?, -50, 'idem-neg')",
                UUID.randomUUID(), tenantA, venueA, session.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invalidZeroAndNegativeQuantitiesAreRejected() {
        CustomerSession session = createActiveSession(tenantA, venueA, resourceA, "+919876543211");
        ServerSideCart cart = serverSideCartRepository.save(ServerSideCart.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(session.getId()).subtotalPaise(0L).currency("INR").build());

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO cart_item (id, tenant_id, cart_id, menu_item_id, quantity, unit_price_paise, line_total_paise) VALUES (?, ?, ?, ?, 0, 16000, 0)",
                UUID.randomUUID(), tenantA, cart.getId(), menuItemA))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO cart_item (id, tenant_id, cart_id, menu_item_id, quantity, unit_price_paise, line_total_paise) VALUES (?, ?, ?, ?, 21, 16000, 336000)",
                UUID.randomUUID(), tenantA, cart.getId(), menuItemA))
                .isInstanceOf(DataIntegrityViolationException.class);

        CustomerOrder order = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(session.getId())
                .status(OrderStatus.PLACED).totalPaise(16000L).currency("INR").idempotencyKey("idem-qty-test").build());

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO order_item (id, tenant_id, order_id, menu_item_id, name_snapshot, unit_price_paise, quantity, line_total_paise) VALUES (?, ?, ?, ?, 'Filter Kaapi', 16000, 0, 0)",
                UUID.randomUUID(), tenantA, order.getId(), menuItemA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void duplicateActiveSessionForSameCustomerInSameVenueIsRejectedWhileInactiveSessionsAndCrossVenueAreAllowed() {
        String mobile = "+919876500001";
        String mobileHash = cryptoService.hashMobile(mobile);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // Create ACTIVE session at Venue A1
        customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA).resourceId(resourceA)
                .mobileHash(mobileHash).mobileEnc(cryptoService.encryptMobile(mobile))
                .state(SessionState.ACTIVE).activatedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build());

        // Attempting a second PENDING_STAFF_CONFIRMATION or ACTIVE session for same mobile in Venue A1 must fail
        assertThatThrownBy(() -> customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA).resourceId(resourceA)
                .mobileHash(mobileHash).mobileEnc(cryptoService.encryptMobile(mobile))
                .state(SessionState.PENDING_STAFF_CONFIRMATION).lastActivityAt(now).expiresAt(now.plusHours(6)).build()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Same mobile at Venue A2 IS allowed
        CustomerSession otherVenueSession = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA2).resourceId(resourceA2)
                .mobileHash(mobileHash).mobileEnc(cryptoService.encryptMobile(mobile))
                .state(SessionState.ACTIVE).activatedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build());
        assertThat(otherVenueSession.getId()).isNotNull();

        // Multiple historical inactive sessions at Venue A1 ARE allowed
        CustomerSession ended1 = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA).resourceId(resourceA)
                .mobileHash(mobileHash).state(SessionState.ENDED_MANUAL)
                .endReason(SessionEndReason.MANUAL).endedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build());
        CustomerSession ended2 = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantA).venueId(venueA).resourceId(resourceA)
                .mobileHash(mobileHash).state(SessionState.EXPIRED)
                .endReason(SessionEndReason.IDLE).endedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build());
        assertThat(ended1.getId()).isNotNull();
        assertThat(ended2.getId()).isNotNull();
    }

    @Test
    void duplicateOrderIdempotencyKeyForSameSessionIsRejected() {
        CustomerSession session1 = createActiveSession(tenantA, venueA, resourceA, "+919876543212");
        CustomerSession session2 = createActiveSession(tenantA, venueA, resourceA, "+919876543213");
        String idemKey = UUID.randomUUID().toString();

        customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(session1.getId())
                .status(OrderStatus.PLACED).totalPaise(16000L).currency("INR").idempotencyKey(idemKey).build());

        // Same session + same idempotency_key must fail
        assertThatThrownBy(() -> customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(session1.getId())
                .status(OrderStatus.PLACED).totalPaise(16000L).currency("INR").idempotencyKey(idemKey).build()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Different session + same idempotency_key succeeds
        CustomerOrder otherSessionOrder = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(session2.getId())
                .status(OrderStatus.PLACED).totalPaise(16000L).currency("INR").idempotencyKey(idemKey).build());
        assertThat(otherSessionOrder.getId()).isNotNull();
    }

    @Test
    void foreignKeyViolationsAreRejected() {
        UUID unknownId = UUID.randomUUID();
        assertThatThrownBy(() -> qrCredentialRepository.save(QrCredential.builder()
                .tenantId(unknownId).resourceId(resourceA).tokenHash(cryptoService.sha256Hex("bad-fk-1"))
                .version(1).status(QrCredentialStatus.ACTIVE).build()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> otpChallengeRepository.save(OtpChallenge.builder()
                .tenantId(tenantA).venueId(unknownId).resourceId(resourceA)
                .mobileHash(cryptoService.hashMobile("+919876543214"))
                .mobileEnc(cryptoService.encryptMobile("+919876543214"))
                .otpHash(cryptoService.hashOtp("123456", cryptoService.generateSaltHex()))
                .salt(cryptoService.generateSaltHex())
                .status(OtpChallengeStatus.SENT)
                .expiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5))
                .build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void tenantScopedRepositoriesNeverLeakRecordsAcrossTenants() {
        String qrHashA = cryptoService.sha256Hex("tenant-a-qr");
        QrCredential qrA = qrCredentialRepository.save(QrCredential.builder()
                .tenantId(tenantA).resourceId(resourceA).tokenHash(qrHashA)
                .version(1).status(QrCredentialStatus.ACTIVE).build());

        CustomerSession sessionA = createActiveSession(tenantA, venueA, resourceA, "+919876543215");
        ServerSideCart cartA = serverSideCartRepository.save(ServerSideCart.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(sessionA.getId()).subtotalPaise(16000L).currency("INR").build());
        CartItem cartItemA = cartItemRepository.save(CartItem.builder()
                .tenantId(tenantA).cartId(cartA.getId()).menuItemId(menuItemA)
                .quantity(1).unitPricePaise(16000L).lineTotalPaise(16000L).build());
        CustomerOrder orderA = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantA).venueId(venueA).sessionId(sessionA.getId())
                .status(OrderStatus.PLACED).totalPaise(16000L).currency("INR").idempotencyKey("iso-key-1").build());
        OrderItem orderItemA = orderItemRepository.save(OrderItem.builder()
                .tenantId(tenantA).orderId(orderA.getId()).menuItemId(menuItemA)
                .nameSnapshot("Filter Kaapi").unitPricePaise(16000L).quantity(1).lineTotalPaise(16000L).build());

        // Cross-tenant queries using tenantB MUST return empty
        assertThat(qrCredentialRepository.findByTenantIdAndId(tenantB, qrA.getId())).isEmpty();
        assertThat(qrCredentialRepository.findByTenantIdAndTokenHash(tenantB, qrHashA)).isEmpty();
        assertThat(customerSessionRepository.findByTenantIdAndId(tenantB, sessionA.getId())).isEmpty();
        assertThat(menuItemRepository.findByTenantIdAndId(tenantB, menuItemA)).isEmpty();
        assertThat(menuItemRepository.findAllByTenantId(tenantB, PageRequest.of(0, 50))).isEmpty();
        assertThat(serverSideCartRepository.findByTenantIdAndSessionId(tenantB, sessionA.getId())).isEmpty();
        assertThat(cartItemRepository.findByTenantIdAndId(tenantB, cartItemA.getId())).isEmpty();
        assertThat(customerOrderRepository.findByTenantIdAndId(tenantB, orderA.getId())).isEmpty();
        assertThat(customerOrderRepository.findByTenantIdAndSessionIdAndIdempotencyKey(tenantB, sessionA.getId(), "iso-key-1")).isEmpty();
        assertThat(orderItemRepository.findByTenantIdAndId(tenantB, orderItemA.getId())).isEmpty();
    }

    private CustomerSession createActiveSession(UUID tenantId, UUID venueId, UUID resourceId, String mobile) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantId)
                .venueId(venueId)
                .resourceId(resourceId)
                .mobileHash(cryptoService.hashMobile(mobile))
                .mobileEnc(cryptoService.encryptMobile(mobile))
                .state(SessionState.ACTIVE)
                .activatedAt(now)
                .lastActivityAt(now)
                .expiresAt(now.plusHours(6))
                .build());
    }
}
