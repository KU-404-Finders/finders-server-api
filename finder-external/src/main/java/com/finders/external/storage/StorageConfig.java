package com.finders.external.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageConfig {

    @Bean
    @ConditionalOnProperty(name = "storage.provider", havingValue = "local", matchIfMissing = true)
    public ObjectStorageService localObjectStorageService(StorageProperties storageProperties) {
        return new LocalObjectStorageService(storageProperties.getLocal());
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "storage.provider", havingValue = "s3")
    public S3Client s3Client(StorageProperties storageProperties) {
        StorageProperties.S3 s3 = storageProperties.getS3();
        return S3Client.builder()
                .region(Region.of(s3.getRegion()))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "storage.provider", havingValue = "s3")
    public ObjectStorageService s3ObjectStorageService(S3Client s3Client, StorageProperties storageProperties) {
        return new S3ObjectStorageService(s3Client, storageProperties.getS3());
    }
}