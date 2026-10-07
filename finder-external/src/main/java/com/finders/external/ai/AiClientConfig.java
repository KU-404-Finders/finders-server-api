package com.finders.external.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.Optional;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiClientConfig {
    @Bean
    @ConditionalOnProperty(name = "finders.ai.enabled", havingValue = "true")
    public AiInferenceClient httpAiInferenceClient(AiProperties properties) {
        URI base = URI.create(properties.getBaseUrl());
        if (!("http".equals(base.getScheme()) || "https".equals(base.getScheme()))
                || base.getHost() == null || base.getUserInfo() != null
                || base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalArgumentException("finders.ai.base-url must be a configured internal HTTP endpoint");
        }
        if (properties.getConnectTimeout().isNegative() || properties.getConnectTimeout().isZero()
                || properties.getReadTimeout().isNegative() || properties.getReadTimeout().isZero()) {
            throw new IllegalArgumentException("AI request timeouts must be positive");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeout());
        factory.setReadTimeout(properties.getReadTimeout());
        return new HttpAiInferenceClient(RestClient.builder().baseUrl(base.toString())
                .requestFactory(factory).build(), properties);
    }

    @Bean
    @ConditionalOnProperty(name = "finders.ai.enabled", havingValue = "false", matchIfMissing = true)
    public AiInferenceClient disabledAiInferenceClient() {
        return new AiInferenceClient() {
            @Override public Optional<TextAttributesResult> extractAttributes(String text) {
                return Optional.empty();
            }
            @Override public Optional<EmbeddingResult> embedImage(byte[] image, String contentType) {
                return Optional.empty();
            }
            @Override public boolean isAvailable() { return false; }
        };
    }
}
