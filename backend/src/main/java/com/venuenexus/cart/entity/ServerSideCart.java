package com.venuenexus.cart.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.venuenexus.common.entity.BaseAuditableEntity;
import com.venuenexus.common.util.MoneyUtils;
import com.venuenexus.session.entity.CustomerSession;
import com.venuenexus.venue.entity.Location;
import com.venuenexus.venue.entity.Tenant;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server-side shopping cart bound 1:1 to an active {@link CustomerSession}.
 * Subtotal is always recalculated server-side from persisted {@code menu_item} prices.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
    name = "server_side_cart",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_server_side_cart_session", columnNames = {"session_id"})
    }
)
public class ServerSideCart extends BaseAuditableEntity {

    @NotNull
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @Column(name = "venue_id", nullable = false)
    private UUID venueId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "venue_id", insertable = false, updatable = false)
    private Location venue;

    @NotNull
    @Column(name = "session_id", nullable = false, unique = true)
    private UUID sessionId;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", insertable = false, updatable = false)
    private CustomerSession session;

    @Builder.Default
    @NotNull
    @Min(0)
    @Column(name = "subtotal_paise", nullable = false)
    private Long subtotalPaise = 0L;

    @Builder.Default
    @NotBlank
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder.Default
    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CartItem> items = new ArrayList<>();

    @Transient
    public BigDecimal getSubtotal() {
        return subtotalPaise == null ? BigDecimal.ZERO : MoneyUtils.paiseToBigDecimal(subtotalPaise);
    }

    public void recalculateSubtotal() {
        long sum = 0L;
        for (CartItem item : items) {
            sum = Math.addExact(sum, item.getLineTotalPaise());
        }
        this.subtotalPaise = sum;
    }
}
