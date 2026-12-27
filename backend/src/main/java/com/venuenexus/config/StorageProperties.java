package com.venuenexus.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed configuration for QR sheet object storage ({@code nexus.storage.*}).
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "nexus.storage")
public class StorageProperties {

    @NotNull
    private StorageProviderMode provider = StorageProviderMode.LOCAL;

    @Min(1)
    @Max(10080)
    private int presignTtlMinutes = 15;

    @NotBlank
    @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", message = "qrSheetsBucket must be a valid S3 bucket name")
    private String qrSheetsBucket = "qr-sheets";

    private String minioEndpoint = "http://127.0.0.1:9000";

    private String minioPublicEndpoint = "";

    private String minioAccessKey = "";

    private String minioSecretKey = "";

    @NotBlank
    private String minioRegion = "us-east-1";

    @NotBlank
    private String localBasePath = "./data/object-store";

    public enum StorageProviderMode {
        MINIO,
        LOCAL
    }

    @Override
    public String toString() {
        return "StorageProperties[provider=" + provider + ", presignTtlMinutes=" + presignTtlMinutes
                + ", qrSheetsBucket=" + qrSheetsBucket + ", minioRegion=" + minioRegion + "]";
    }
}
