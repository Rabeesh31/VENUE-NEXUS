package com.venuenexus.receipt.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Gap-free daily receipt sequence counter per tenant and venue.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "receipt_counter")
public class ReceiptCounter {

    @NotNull
    @EmbeddedId
    private ReceiptCounterId id;

    @Column(name = "tenant_id", insertable = false, updatable = false)
    private UUID tenantId;

    @Min(0)
    @Builder.Default
    @Column(name = "last_seq", nullable = false)
    private int lastSeq = 0;
}
