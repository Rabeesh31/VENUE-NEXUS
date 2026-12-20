package com.venuenexus.dev;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.catalogue.seed.DemoCatalogueSeedService;
import com.venuenexus.identity.entity.AppUser;
import com.venuenexus.identity.repository.AppUserRepository;
import com.venuenexus.settings.entity.AutoLogoutTrigger;
import com.venuenexus.settings.entity.FeatureFlag;
import com.venuenexus.settings.entity.FeatureFlagId;
import com.venuenexus.settings.entity.LocationSetting;
import com.venuenexus.settings.entity.LocationSettingId;
import com.venuenexus.settings.entity.OrderCutoffRule;
import com.venuenexus.settings.entity.PaymentMode;
import com.venuenexus.settings.repository.FeatureFlagRepository;
import com.venuenexus.settings.repository.LocationSettingRepository;
import com.venuenexus.ticket.entity.StaffDepartment;
import com.venuenexus.ticket.entity.StaffDepartmentId;
import com.venuenexus.ticket.repository.StaffDepartmentRepository;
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
 * Idempotent Sprint 3 operational seed loader for both demo tenants.
 * Ensures Kitchen/Bar/Dessert departments, staff_department mappings, location_setting,
 * and feature_flag defaults exist without duplicating or overwriting existing records.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DemoSprint3SeedService {

    private static final String SEED_PATH = "db/seed/demo-sprint3-seed.json";
    private static final String DEMO_NON_LOGIN_HASH = "$2a$10$demo.placeholder.hash.not.for.login";

    private final ObjectMapper objectMapper;
    private final DemoCatalogueSeedService catalogueSeedService;
    private final TenantRepository tenantRepository;
    private final OrganisationRepository organisationRepository;
    private final LocationRepository locationRepository;
    private final DepartmentRepository departmentRepository;
    private final AppUserRepository appUserRepository;
    private final StaffDepartmentRepository staffDepartmentRepository;
    private final LocationSettingRepository locationSettingRepository;
    private final FeatureFlagRepository featureFlagRepository;

    @Transactional
    public int seedIfMissing() {
        catalogueSeedService.seedIfMissing();
        Sprint3SeedPayload payload = loadPayload();
        int createdRecords = 0;

        for (SeedTenantConfig spec : payload.tenants()) {
            Tenant tenant = tenantRepository.findByName(spec.tenantName())
                    .orElseGet(() -> tenantRepository.save(Tenant.builder()
                            .name(spec.tenantName())
                            .status("ACTIVE")
                            .branding("{}")
                            .build()));

            Organisation org = organisationRepository.findByTenantIdAndName(tenant.getId(), spec.organisationName())
                    .orElseGet(() -> organisationRepository.save(Organisation.builder()
                            .tenantId(tenant.getId())
                            .name(spec.organisationName())
                            .status("ACTIVE")
                            .build()));

            Location venue = locationRepository
                    .findByTenantIdAndOrganisationIdAndName(tenant.getId(), org.getId(), spec.venueName())
                    .orElseGet(() -> locationRepository.save(Location.builder()
                            .tenantId(tenant.getId())
                            .organisationId(org.getId())
                            .name(spec.venueName())
                            .timezone("Asia/Kolkata")
                            .currency("INR")
                            .config("{}")
                            .build()));

            Map<String, Department> deptMap = new HashMap<>();
            for (SeedDept deptSpec : spec.departments()) {
                Department dept = departmentRepository
                        .findByTenantIdAndLocationIdAndName(tenant.getId(), venue.getId(), deptSpec.name())
                        .orElseGet(() -> departmentRepository.save(Department.builder()
                                .tenantId(tenant.getId())
                                .locationId(venue.getId())
                                .name(deptSpec.name())
                                .departmentType(deptSpec.departmentType())
                                .build()));
                deptMap.put(dept.getName(), dept);
            }

            for (SeedStaff staffSpec : spec.staffAssignments()) {
                UUID primaryDeptId = staffSpec.departments().isEmpty()
                        ? null
                        : deptMap.get(staffSpec.departments().get(0)) != null
                                ? deptMap.get(staffSpec.departments().get(0)).getId()
                                : null;

                AppUser user = appUserRepository.findByEmailIgnoreCase(staffSpec.email())
                        .orElseGet(() -> appUserRepository.save(AppUser.builder()
                                .tenantId(tenant.getId())
                                .organisationId(org.getId())
                                .locationId(venue.getId())
                                .departmentId(primaryDeptId)
                                .email(staffSpec.email())
                                .passwordHash(DEMO_NON_LOGIN_HASH)
                                .displayName(staffSpec.displayName())
                                .role(staffSpec.role())
                                .status("ACTIVE")
                                .available(true)
                                .failedLoginCount(0)
                                .build()));

                for (String deptCode : staffSpec.departments()) {
                    StaffDepartmentId sdId = new StaffDepartmentId(tenant.getId(), user.getId(), deptCode);
                    if (!staffDepartmentRepository.existsByTenantIdAndId(tenant.getId(), sdId)) {
                        staffDepartmentRepository.save(StaffDepartment.builder().id(sdId).build());
                        createdRecords++;
                    }
                }
            }

            LocationSettingId settingId = new LocationSettingId(tenant.getId(), venue.getId());
            if (!locationSettingRepository.existsByTenantIdAndId(tenant.getId(), settingId)) {
                locationSettingRepository.save(LocationSetting.builder()
                        .id(settingId)
                        .paymentMode(PaymentMode.valueOf(spec.locationSetting().paymentMode()))
                        .offlineSettlementEnabled(spec.locationSetting().offlineSettlementEnabled())
                        .autoLogoutTrigger(AutoLogoutTrigger.valueOf(spec.locationSetting().autoLogoutTrigger()))
                        .refundWindowDays(spec.locationSetting().refundWindowDays())
                        .orderCutoffRule(OrderCutoffRule.valueOf(spec.locationSetting().orderCutoffRule()))
                        .build());
                createdRecords++;
            }

            for (SeedFlag flagSpec : spec.featureFlags()) {
                FeatureFlagId flagId = new FeatureFlagId(tenant.getId(), venue.getId(), flagSpec.flag());
                if (!featureFlagRepository.existsByTenantIdAndId(tenant.getId(), flagId)) {
                    featureFlagRepository.save(FeatureFlag.builder()
                            .id(flagId)
                            .enabled(flagSpec.enabled())
                            .build());
                    createdRecords++;
                }
            }
        }

        log.info("Sprint 3 demo seed completed: inserted {} new records (existing records preserved)", createdRecords);
        return createdRecords;
    }

    private Sprint3SeedPayload loadPayload() {
        ClassPathResource resource = new ClassPathResource(SEED_PATH);
        try (InputStream is = resource.getInputStream()) {
            return objectMapper.readValue(is, Sprint3SeedPayload.class);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read Sprint 3 seed file: " + SEED_PATH, ex);
        }
    }

    public record Sprint3SeedPayload(List<SeedTenantConfig> tenants) {}

    public record SeedTenantConfig(
            String tenantName,
            String organisationName,
            String venueName,
            List<SeedDept> departments,
            List<SeedStaff> staffAssignments,
            SeedLocationSetting locationSetting,
            List<SeedFlag> featureFlags
    ) {}

    public record SeedDept(String name, String departmentType) {}

    public record SeedStaff(String email, String displayName, String role, List<String> departments) {}

    public record SeedLocationSetting(
            String paymentMode,
            boolean offlineSettlementEnabled,
            String autoLogoutTrigger,
            int refundWindowDays,
            String orderCutoffRule
    ) {}

    public record SeedFlag(String flag, boolean enabled) {}
}
