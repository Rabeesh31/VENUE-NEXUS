package com.venuenexus.standalone;

import com.venuenexus.port.ResourcePort;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * STAND-IN: replaced by Phase 1 {@code ResourceService} adapter on merge.
 *
 * <p>Reads tenant-scoped resource metadata from the V3-aligned {@code resource} table
 * ({@code location_id}, {@code display_name}, {@code status}).
 */
@Component
@Profile({"standalone", "test"})
public class JdbcResourcePort implements ResourcePort {

    private static final String SELECT_SQL = """
            SELECT id, tenant_id, location_id, display_name, status
            FROM resource
            WHERE tenant_id = ? AND id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcResourcePort(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<ResourcePort.ResourceInfo> find(UUID tenantId, UUID resourceId) {
        List<ResourcePort.ResourceInfo> rows = jdbcTemplate.query(
                SELECT_SQL,
                (rs, rowNum) -> new ResourcePort.ResourceInfo(
                        rs.getObject("id", UUID.class),
                        rs.getObject("tenant_id", UUID.class),
                        rs.getObject("location_id", UUID.class),
                        rs.getString("display_name"),
                        ResourcePort.ResourceStatus.valueOf(rs.getString("status"))
                ),
                tenantId,
                resourceId
        );
        return rows.stream().findFirst();
    }
}
