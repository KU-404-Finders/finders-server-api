package com.finders.external.ai;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

@Getter @Setter
@ConfigurationProperties(prefix = "finders.ai")
public class AiProperties {
    private boolean enabled = false;
    private String baseUrl = "http://127.0.0.1:8000";
    private Duration connectTimeout = Duration.ofSeconds(2);
    private Duration readTimeout = Duration.ofSeconds(120);
    private String textModel = "fastino/gliner2-multi-v1";
    private String textRevision = "ce747d79a8e362d3dee0b0b26d1201f7f1a8615a";
    private String textSchemaVersion = "physical-attributes-v1";
    private String textNormalizationVersion = "gliner-campus-v4";
    private String textInputVersion = "title-newline-content-v1";
    private String imageModel = "facebook/dinov2-base";
    private String imageRevision = "f9e44c814b77203eaa57a6bdbbd535f21ede1415";
    private String imageEncodingVersion = "dinov2-exif-rgb-bit224-cls-l2-v1";
}
