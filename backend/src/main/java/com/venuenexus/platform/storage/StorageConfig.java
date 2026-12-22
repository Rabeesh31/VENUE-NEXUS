package com.venuenexus.platform.storage;

import com.venuenexus.config.NexusProperties;
import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

/**
 * Selects {@link MinioObjectStore} or {@link LocalObjectStore} based on {@code nexus.storage.provider}.
 */
@Configuration
public class StorageConfig {

    @Bean
    @ConditionalOnProperty(prefix = "nexus.storage", name = "provider", havingValue = "minio")
    public MinioClient minioClient(NexusProperties properties) {
        NexusProperties.StorageProperties storage = properties.getStorage();
        return MinioClient.builder()
                .endpoint(storage.getMinioEndpoint())
                .credentials(storage.getMinioAccessKey(), storage.getMinioSecretKey())
                .build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "nexus.storage", name = "provider", havingValue = "minio")
    public ObjectStore minioObjectStore(MinioClient minioClient) {
        return new MinioObjectStore(minioClient);
    }

    @Bean
    @ConditionalOnMissingBean(ObjectStore.class)
    public ObjectStore localObjectStore(NexusProperties properties) {
        return new LocalObjectStore(Path.of(properties.getStorage().getLocalBasePath()));
    }
}

