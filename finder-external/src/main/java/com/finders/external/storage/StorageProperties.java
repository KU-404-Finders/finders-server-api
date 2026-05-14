package com.finders.external.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "storage")
public class StorageProperties {

    private String provider = "local";

    private final Local local = new Local();

    @Getter
    @Setter
    public static class Local {
        private String basePath = "./uploads";
        private String publicBaseUrl = "http://localhost:8080/uploads";
    }
}
