package com.venuenexus.db;

import com.venuenexus.cart.entity.CartItem;
import com.venuenexus.cart.entity.ServerSideCart;
import com.venuenexus.cart.repository.CartItemRepository;
import com.venuenexus.cart.repository.ServerSideCartRepository;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.common.security.SensitiveDataCryptoService;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.order.entity.CustomerOrder;
import com.venuenexus.order.entity.OrderItem;
import com.venuenexus.order.entity.OrderStatus;
import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.otp.entity.OtpChallenge;
import com.venuenexus.otp.entity.OtpChallengeStatus;
import com.venuenexus.otp.repository.OtpChallengeRepository;
import com.venuenexus.resource.entity.QrCredential;
import com.venuenexus.resource.entity.QrCredentialStatus;
import com.venuenexus.resource.entity.Resource;
import com.venuenexus.resource.repository.QrCredentialRepository;
import com.venuenexus.resource.repository.ResourceRepository;
import com.venuenexus.session.entity.CustomerSession;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class Sprint2EntitiesAndRepositoriesIntegrationTest extends AbstractPostgresIntegrationTest {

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

    private UUID tenantId;
    private UUID venueId;
    private UUID resourceId;

    @BeforeEach
    void setUp() {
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

        Tenant tenant = tenantRepository.save(Tenant.builder().name("Entity Test Tenant").status("ACTIVE").branding("{}").build());
        tenantId = tenant.getId();
        Organisation org = organisationRepository.save(Organisation.builder().tenantId(tenantId).name("Entity Test Org").status("ACTIVE").build());
        Location venue = locationRepository.save(Location.builder().tenantId(tenantId).organisationId(org.getId()).name("Entity Test Venue").timezone("Asia/Kolkata").currency("INR").config("{}").build());
        venueId = venue.getId();
        Resource resource = resourceRepository.save(Resource.builder()
                .tenantId(tenantId).locationId(venueId).resourceCode("T7").displayName("Table 7")
                .resourceType("TABLE").status("AVAILABLE").activationPolicy("STAFF_CONFIRM").capabilities("{}").build());
        resourceId = resource.getId();
    }

    @Test
    void qrCredentialCreateResolveRevokeAndReissueLifecycle() {
        String hashV1 = cryptoService.sha256Hex("secret-token-v1");
        QrCredential v1 = qrCredentialRepository.save(QrCredential.builder()
                .tenantId(tenantId).resourceId(resourceId).tokenHash(hashV1).version(1).status(QrCredentialStatus.ACTIVE).build());

        assertThat(qrCredentialRepository.findActiveByTokenHash(hashV1)).isPresent();
        assertThat(qrCredentialRepository.findMaxVersionByTenantIdAndResourceId(tenantId, resourceId)).isEqualTo(1);

        // Revoke v1 and issue v2
        String hashV2 = cryptoService.sha256Hex("secret-token-v2");
        v1.revoke("Rotated", null);
        qrCredentialRepository.save(v1);

        QrCredential v2 = qrCredentialRepository.save(QrCredential.builder()
                .tenantId(tenantId).resourceId(resourceId).tokenHash(hashV2).version(2).status(QrCredentialStatus.ACTIVE).build());
        v1.setReplacedByCredentialId(v2.getId());
        qrCredentialRepository.save(v1);

        assertThat(qrCredentialRepository.findActiveByTokenHash(hashV1)).isEmpty();
        assertThat(qrCredentialRepository.findActiveByTokenHash(hashV2)).isPresent();
        assertThat(qrCredentialRepository.findMaxVersionByTenantIdAndResourceId(tenantId, resourceId)).isEqualTo(2);
    }

    @Test
    void otpChallengeStoresOnlyHashAndEncryptedMobileAndSupportsLookup() {
        String mobile = "+919876543210";
        String salt = cryptoService.generateSaltHex();
        String otpHash = cryptoService.hashOtp("482913", salt);
        String mobileHash = cryptoService.hashMobile(mobile);
        byte[] mobileEnc = cryptoService.encryptMobile(mobile);
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5);

        OtpChallenge saved = otpChallengeRepository.save(OtpChallenge.builder()
                .tenantId(tenantId).venueId(venueId).resourceId(resourceId)
                .mobileHash(mobileHash).mobileEnc(mobileEnc)
                .otpHash(otpHash).salt(salt)
                .status(OtpChallengeStatus.SENT).attempts((short) 0).maxAttempts((short) 3)
                .expiresAt(expiresAt).build());

        OtpChallenge loaded = otpChallengeRepository
                .findTopByTenantIdAndMobileHashOrderByCreatedAtDesc(tenantId, mobileHash)
                .orElseThrow();

        assertThat(loaded.getId()).isEqualTo(saved.getId());
        assertThat(loaded.getExpiresAt()).isNotNull();
        assertThat(cryptoService.decryptMobile(loaded.getMobileEnc())).isEqualTo(mobile);
        assertThat(cryptoService.verifyOtpConstantTime("482913", loaded.getSalt(), loaded.getOtpHash())).isTrue();
        assertThat(cryptoService.verifyOtpConstantTime("000000", loaded.getSalt(), loaded.getOtpHash())).isFalse();
    }

    @Test
    void customerSessionSupportsOptimisticLockingAndActiveLookup() {
        String mobileHash = cryptoService.hashMobile("+919811122233");
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        CustomerSession created = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantId).venueId(venueId).resourceId(resourceId)
                .mobileHash(mobileHash).state(SessionState.PENDING_STAFF_CONFIRMATION)
                .lastActivityAt(now).expiresAt(now.plusHours(6)).build());

        assertThat(customerSessionRepository
                .findActiveOrPendingByTenantIdAndVenueIdAndMobileHash(tenantId, venueId, mobileHash))
                .isPresent();

        // Simulate two concurrent staff readers holding the same version
        CustomerSession staff1Copy = customerSessionRepository.findByTenantIdAndId(tenantId, created.getId()).orElseThrow();
        CustomerSession staff2Copy = customerSessionRepository.findByTenantIdAndId(tenantId, created.getId()).orElseThrow();

        staff1Copy.setState(SessionState.ACTIVE);
        staff1Copy.setActivatedAt(now);
        customerSessionRepository.save(staff1Copy);

        staff2Copy.setState(SessionState.REVOKED);
        assertThatThrownBy(() -> customerSessionRepository.save(staff2Copy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void menuCartAndOrderPersistWithSnapshotsUnchangedAfterMenuPriceUpdate() {
        MenuItem dosa = menuItemRepository.save(MenuItem.builder()
                .tenantId(tenantId).venueId(venueId).name("Masala Dosa")
                .description("Crispy rice crepe with potato masala")
                .pricePaise(24000L).currency("INR").category("Snacks").department("KITCHEN")
                .dietaryTags(List.of("VEG", "VEGAN", "GLUTEN_FREE")).available(true).sortOrder(1).build());

        assertThat(dosa.getPrice()).isEqualByComparingTo(new BigDecimal("240.00"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        CustomerSession session = customerSessionRepository.save(CustomerSession.builder()
                .tenantId(tenantId).venueId(venueId).resourceId(resourceId)
                .mobileHash(cryptoService.hashMobile("+919822233344")).state(SessionState.ACTIVE)
                .activatedAt(now).lastActivityAt(now).expiresAt(now.plusHours(6)).build());

        // Persist cart
        ServerSideCart cart = serverSideCartRepository.save(ServerSideCart.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(session.getId())
                .subtotalPaise(0L).currency("INR").build());

        long lineTotal = MoneyUtils.multiplyPaise(dosa.getPricePaise(), 2);
        cartItemRepository.save(CartItem.builder()
                .tenantId(tenantId).cartId(cart.getId()).menuItemId(dosa.getId())
                .quantity(2).unitPricePaise(dosa.getPricePaise()).lineTotalPaise(lineTotal)
                .notes("Extra crisp").build());
        cart.setSubtotalPaise(lineTotal);
        serverSideCartRepository.save(cart);

        ServerSideCart loadedCart = serverSideCartRepository.findDetailedByTenantIdAndSessionId(tenantId, session.getId()).orElseThrow();
        assertThat(loadedCart.getItems()).hasSize(1);
        assertThat(loadedCart.getSubtotal()).isEqualByComparingTo(new BigDecimal("480.00"));

        // Place idempotent order with snapshot
        String idemKey = UUID.randomUUID().toString();
        CustomerOrder savedOrder = customerOrderRepository.save(CustomerOrder.builder()
                .tenantId(tenantId).venueId(venueId).sessionId(session.getId())
                .orderNumber("ORD-1001").status(OrderStatus.PLACED)
                .totalPaise(lineTotal).currency("INR").idempotencyKey(idemKey).placedAt(now).build());
        OrderItem snapshotItem = OrderItem.builder()
                .tenantId(tenantId).orderId(savedOrder.getId()).menuItemId(dosa.getId())
                .nameSnapshot(dosa.getName()).unitPricePaise(dosa.getPricePaise())
                .quantity(2).lineTotalPaise(lineTotal).departmentSnapshot(dosa.getDepartment())
                .notes("Extra crisp").build();
        savedOrder.getItems().add(snapshotItem);
        customerOrderRepository.save(savedOrder);

        // Mutate menu item price and name AFTER order placement
        dosa.setPrice(new BigDecimal("350.00"));
        dosa.setName("Ghee Masala Dosa");
        menuItemRepository.save(dosa);

        // Verify order snapshot remains completely immutable at original 240.00 / 480.00
        CustomerOrder reloadedOrder = customerOrderRepository
                .findDetailedByTenantIdAndSessionIdAndIdempotencyKey(tenantId, session.getId(), idemKey)
                .orElseThrow();
        assertThat(reloadedOrder.getTotal()).isEqualByComparingTo(new BigDecimal("480.00"));
        assertThat(reloadedOrder.getItems()).hasSize(1);
        assertThat(reloadedOrder.getItems().get(0).getNameSnapshot()).isEqualTo("Masala Dosa");
        assertThat(reloadedOrder.getItems().get(0).getUnitPrice()).isEqualByComparingTo(new BigDecimal("240.00"));
        assertThat(customerOrderRepository.sumNonCancelledTotalPaiseByTenantIdAndSessionId(tenantId, session.getId()))
                .isEqualTo(48000L);
    }
}
