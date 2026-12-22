package com.venuenexus.dev;

import com.venuenexus.catalogue.entity.MenuItem;
import com.venuenexus.catalogue.repository.MenuItemRepository;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.resource.domain.Resource;
import com.venuenexus.resource.domain.ResourceType;
import com.venuenexus.resource.repo.ResourceRepository;
import com.venuenexus.venue.entity.Department;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Organisation;
import com.venuenexus.venue.entity.Space;
import com.venuenexus.venue.entity.Tenant;
import com.venuenexus.venue.repository.DepartmentRepository;
import com.venuenexus.venue.repository.LocationRepository;
import com.venuenexus.venue.repository.OrganisationRepository;
import com.venuenexus.venue.repository.SpaceRepository;
import com.venuenexus.venue.repository.TenantRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@Profile("local")
public class LocalBootstrapConfig {

    @Bean
    CommandLineRunner localBootstrap(
            TenantRepository tenantRepository,
            OrganisationRepository organisationRepository,
            LocationRepository locationRepository,
            SpaceRepository spaceRepository,
            DepartmentRepository departmentRepository,
            ResourceRepository resourceRepository,
            MenuItemRepository menuItemRepository,
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            @Value("${venuenexus.dev.bootstrap-enabled:false}") boolean enabled,
            @Value("${venuenexus.dev.admin-email:admin@localhost}") String email,
            @Value("${venuenexus.dev.admin-password:}") String password) {
        return args -> {
            if (!enabled || password.isBlank()) {
                return;
            }

            Tenant tenant = tenantRepository.findByName("Local Demo Tenant")
                    .orElseGet(() -> tenantRepository.save(Tenant.builder()
                            .name("Local Demo Tenant")
                            .status("ACTIVE")
                            .branding("{}")
                            .build()));
            Organisation organisation = organisationRepository.findByTenantIdAndName(tenant.getId(), "Local Demo Organisation")
                    .orElseGet(() -> organisationRepository.save(Organisation.builder()
                            .tenantId(tenant.getId())
                            .name("Local Demo Organisation")
                            .status("ACTIVE")
                            .build()));
            Location location = locationRepository
                    .findByTenantIdAndOrganisationIdAndName(
                            tenant.getId(), organisation.getId(), "Local Demo Location")
                    .orElseGet(() -> locationRepository.save(Location.builder()
                        .tenantId(tenant.getId())
                        .organisationId(organisation.getId())
                        .name("Local Demo Location")
                        .timezone("Asia/Kolkata")
                        .currency("INR")
                        .config("{}")
                        .build()));

            if (appUserRepository.findByEmailIgnoreCase(email).isEmpty()) {
                appUserRepository.save(AppUser.builder()
                        .tenantId(tenant.getId())
                        .organisationId(organisation.getId())
                        .locationId(location.getId())
                        .email(email.toLowerCase().trim())
                        .passwordHash(passwordEncoder.encode(password))
                        .displayName("Local Demo Administrator")
                        .role("TENANT_ADMIN")
                        .status("ACTIVE")
                        .available(true)
                        .failedLoginCount(0)
                        .build());
            }

            List<Space> spaces = spaceRepository.findByTenantIdAndLocationId(tenant.getId(), location.getId());
            Space demoSpace = spaces.isEmpty()
                    ? spaceRepository.save(Space.builder()
                            .tenantId(tenant.getId())
                            .locationId(location.getId())
                            .spaceType("ZONE")
                            .name("Main Dining")
                            .build())
                    : spaces.get(0);

            Department demoDept = departmentRepository
                    .findByTenantIdAndLocationIdAndName(tenant.getId(), location.getId(), "Kitchen")
                    .orElseGet(() -> departmentRepository.save(Department.builder()
                            .tenantId(tenant.getId())
                            .locationId(location.getId())
                            .name("Kitchen")
                            .departmentType("KITCHEN")
                            .build()));

            if (resourceRepository.findByTenantIdAndLocationIdAndResourceCode(tenant.getId(), location.getId(), "T-01").isEmpty()) {
                Resource table1 = new Resource(
                        UUID.randomUUID(),
                        tenant.getId(),
                        location.getId(),
                        "T-01",
                        "Table 1",
                        ResourceType.TABLE);
                table1.setSpaceId(demoSpace.getId());
                table1.setDepartmentId(demoDept.getId());
                resourceRepository.save(table1);
            }

            if (menuItemRepository.findByTenantIdAndVenueIdOrderBySortOrderAscNameAsc(tenant.getId(), location.getId()).isEmpty()) {
                for (MenuItem item : List.of(
                        MenuItem.builder()
                                .tenantId(tenant.getId())
                                .venueId(location.getId())
                                .departmentId(demoDept.getId())
                                .name("Masala Chai")
                                .description("Spiced Indian milk tea brewed fresh.")
                                .pricePaise(6000L)
                                .currency("INR")
                                .category("Beverages")
                                .department("Kitchen")
                                .dietaryTags(List.of("VEG"))
                                .available(true)
                                .sortOrder(1)
                                .build(),
                        MenuItem.builder()
                                .tenantId(tenant.getId())
                                .venueId(location.getId())
                                .departmentId(demoDept.getId())
                                .name("Paneer Tikka")
                                .description("Char-grilled cottage cheese with mint chutney.")
                                .pricePaise(28000L)
                                .currency("INR")
                                .category("Starters")
                                .department("Kitchen")
                                .dietaryTags(List.of("VEG", "GF"))
                                .available(true)
                                .sortOrder(2)
                                .build(),
                        MenuItem.builder()
                                .tenantId(tenant.getId())
                                .venueId(location.getId())
                                .departmentId(demoDept.getId())
                                .name("Margherita Pizza")
                                .description("Wood-fired crust with tomato, mozzarella and basil.")
                                .pricePaise(35000L)
                                .currency("INR")
                                .category("Mains")
                                .department("Kitchen")
                                .dietaryTags(List.of("VEG"))
                                .available(true)
                                .sortOrder(3)
                                .build())) {
                    menuItemRepository.save(item);
                }
            }
        };
    }
}
