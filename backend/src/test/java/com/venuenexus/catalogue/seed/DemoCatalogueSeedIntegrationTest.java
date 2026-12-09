package com.venuenexus.catalogue.seed;

import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.support.AbstractPostgresIntegrationTest;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class DemoCatalogueSeedIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private DataSource dataSource;
    @Autowired private DemoCatalogueSeedService seedService;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private MenuItemRepository menuItemRepository;

    @BeforeEach
    void cleanDb() {
        jdbcTemplate.execute("DELETE FROM order_item");
        jdbcTemplate.execute("DELETE FROM customer_order");
        jdbcTemplate.execute("DELETE FROM cart_item");
        jdbcTemplate.execute("DELETE FROM server_side_cart");
        jdbcTemplate.execute("DELETE FROM menu_item");
        jdbcTemplate.execute("DELETE FROM customer_session");
        jdbcTemplate.execute("DELETE FROM otp_challenge");
        jdbcTemplate.execute("DELETE FROM qr_credential");
        jdbcTemplate.execute("DELETE FROM resource");
        jdbcTemplate.execute("DELETE FROM department");
        jdbcTemplate.execute("DELETE FROM location");
        jdbcTemplate.execute("DELETE FROM organisation");
        jdbcTemplate.execute("DELETE FROM tenant");
    }

    @Test
    void seeds20To40ItemsForEachDemoTenantIdempotentlyWithoutOverwriting() {
        int firstInserted = seedService.seedIfMissing();
        assertThat(firstInserted).isEqualTo(48);

        Tenant aroma = tenantRepository.findByName("Café Aroma Hospitality").orElseThrow();
        Tenant spice = tenantRepository.findByName("Spice Courtyard Kitchens").orElseThrow();

        List<MenuItem> aromaItems = menuItemRepository.findAllByTenantId(aroma.getId(), PageRequest.of(0, 100)).getContent();
        List<MenuItem> spiceItems = menuItemRepository.findAllByTenantId(spice.getId(), PageRequest.of(0, 100)).getContent();

        assertThat(aromaItems).hasSizeBetween(20, 40);
        assertThat(spiceItems).hasSizeBetween(20, 40);
        assertThat(aromaItems).hasSize(24);
        assertThat(spiceItems).hasSize(24);

        // Verify categories & dietary tags populated
        assertThat(aromaItems).extracting(MenuItem::getCategory)
                .contains("Starters", "Main Course", "Snacks", "Beverages", "Desserts");
        assertThat(spiceItems).anyMatch(item -> item.getDietaryTags().contains("VEGAN"));
        assertThat(spiceItems).anyMatch(item -> item.getDietaryTags().contains("NON_VEG"));

        // Modify one existing item price to confirm re-running seed never overwrites existing data
        MenuItem modified = aromaItems.get(0);
        long customPrice = modified.getPricePaise() + 5000L;
        modified.setPricePaise(customPrice);
        menuItemRepository.save(modified);

        // Second run must insert 0 items and preserve customPrice
        int secondInserted = seedService.seedIfMissing();
        assertThat(secondInserted).isZero();

        MenuItem afterSecondSeed = menuItemRepository.findByTenantIdAndId(aroma.getId(), modified.getId()).orElseThrow();
        assertThat(afterSecondSeed.getPricePaise()).isEqualTo(customPrice);
    }

    @Test
    void sqlSeedScriptExecutesIdempotentlyOnCleanPostgres() throws Exception {
        ClassPathResource script = new ClassPathResource("db/seed/demo-catalogue-seed.sql");
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn, script);
            ScriptUtils.executeSqlScript(conn, script);
        }

        Integer tenantCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tenant", Integer.class);
        Integer itemCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM menu_item", Integer.class);
        assertThat(tenantCount).isEqualTo(2);
        assertThat(itemCount).isEqualTo(48);
    }
}
