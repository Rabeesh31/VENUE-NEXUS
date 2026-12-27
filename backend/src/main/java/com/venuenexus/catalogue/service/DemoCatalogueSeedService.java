package com.venuenexus.catalogue.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Organisation;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import com.venuenexus.venue.repository.OrganisationRepository;
import com.venuenexus.venue.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Idempotent loader for Sprint 2 demo catalogue items across the two demo tenants.
 * Inserts only missing tenants/hierarchy/menu items and NEVER overwrites existing records.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoCatalogueSeedService {

    private static final String SEED_RESOURCE_PATH = "db/seed/demo-catalogue-seed.json";

    private final ObjectMapper objectMapper;
    private final TenantRepository tenantRepository;
    private final OrganisationRepository organisationRepository;
    private final LocationRepository locationRepository;
    private final DepartmentRepository departmentRepository;
    private final MenuItemRepository menuItemRepository;

    @Transactional
    public int seedIfMissing() {
        SeedPayload payload = loadSeedPayload();
        int insertedCount = 0;

        for (SeedTenant tenantSpec : payload.tenants()) {
            Tenant tenant = tenantRepository.findByName(tenantSpec.tenantName())
                    .orElseGet(() -> tenantRepository.save(Tenant.builder()
                            .name(tenantSpec.tenantName())
                            .status("ACTIVE")
                            .branding("{}")
                            .build()));

            Organisation org = organisationRepository.findByTenantIdAndName(tenant.getId(), tenantSpec.organisationName())
                    .orElseGet(() -> organisationRepository.save(Organisation.builder()
                            .tenantId(tenant.getId())
                            .name(tenantSpec.organisationName())
                            .status("ACTIVE")
                            .build()));

            Location venue = locationRepository
                    .findByTenantIdAndOrganisationIdAndName(tenant.getId(), org.getId(), tenantSpec.venueName())
                    .orElseGet(() -> locationRepository.save(Location.builder()
                            .tenantId(tenant.getId())
                            .organisationId(org.getId())
                            .name(tenantSpec.venueName())
                            .timezone(tenantSpec.timezone())
                            .currency(tenantSpec.currency())
                            .config("{}")
                            .build()));

            Map<String, UUID> departmentIds = new HashMap<>();
            for (SeedDepartment deptSpec : tenantSpec.departments()) {
                Department dept = departmentRepository
                        .findByTenantIdAndLocationIdAndName(tenant.getId(), venue.getId(), deptSpec.name())
                        .orElseGet(() -> departmentRepository.save(Department.builder()
                                .tenantId(tenant.getId())
                                .locationId(venue.getId())
                                .name(deptSpec.name())
                                .departmentType(deptSpec.departmentType())
                                .build()));
                departmentIds.put(deptSpec.name(), dept.getId());
            }

            for (SeedMenuItem itemSpec : tenantSpec.items()) {
                boolean exists = menuItemRepository
                        .findByTenantIdAndVenueIdAndName(tenant.getId(), venue.getId(), itemSpec.name())
                        .isPresent();
                if (!exists) {
                    MenuItem menuItem = MenuItem.builder()
                            .tenantId(tenant.getId())
                            .venueId(venue.getId())
                            .departmentId(departmentIds.get(itemSpec.department()))
                            .name(itemSpec.name())
                            .description(itemSpec.description())
                            .pricePaise(itemSpec.pricePaise())
                            .currency(tenantSpec.currency())
                            .category(itemSpec.category())
                            .department(itemSpec.department())
                            .dietaryTags(itemSpec.dietaryTags() == null ? List.of() : itemSpec.dietaryTags())
                            .available(itemSpec.available())
                            .sortOrder(itemSpec.sortOrder())
                            .build();
                    menuItemRepository.save(menuItem);
                    insertedCount++;
                }
            }
        }

        log.info("Demo catalogue seed completed: inserted {} new menu items (existing records preserved)", insertedCount);
        return insertedCount;
    }

    private SeedPayload loadSeedPayload() {
        ClassPathResource resource = new ClassPathResource(SEED_RESOURCE_PATH);
        try (InputStream is = resource.getInputStream()) {
            return objectMapper.readValue(is, SeedPayload.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read demo catalogue seed file: " + SEED_RESOURCE_PATH, ex);
        }
    }

    public record SeedPayload(List<SeedTenant> tenants) {}

    public record SeedTenant(
            UUID tenantId,
            String tenantName,
            String organisationName,
            String venueName,
            String timezone,
            String currency,
            List<SeedDepartment> departments,
            List<SeedMenuItem> items
    ) {}

    public record SeedDepartment(String name, String departmentType) {}

    public record SeedMenuItem(
            String name,
            String description,
            String category,
            String department,
            long pricePaise,
            List<String> dietaryTags,
            boolean available,
            int sortOrder
    ) {}
}
