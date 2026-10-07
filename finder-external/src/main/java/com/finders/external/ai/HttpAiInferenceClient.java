package com.finders.external.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
public class HttpAiInferenceClient implements AiInferenceClient {
    private final RestClient restClient;
    private final AiProperties properties;

    @Override
    public Optional<TextAttributesResult> extractAttributes(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Text input is required");
        try {
            TextResponse response = restClient.post().uri("/v1/attributes/text")
                    .contentType(MediaType.APPLICATION_JSON).body(new TextRequest(List.of(text)))
                    .retrieve().body(TextResponse.class);
            if (response == null || response.results() == null || response.results().size() != 1)
                throw new AiInferenceException("Invalid text result count");
            if (!properties.getTextModel().equals(response.model())
                    || !properties.getTextRevision().equals(response.revision())
                    || !properties.getTextSchemaVersion().equals(response.schemaVersion())
                    || !properties.getTextNormalizationVersion().equals(response.normalizationVersion())
                    || !properties.getTextInputVersion().equals(response.inputVersion()))
                throw new AiInferenceException("Unexpected text pipeline fingerprint");
            TextResult result = response.results().getFirst();
            TextAttributesResult attributes = new TextAttributesResult(response.model(), response.revision(),
                    response.schemaVersion(), response.normalizationVersion(), response.inputVersion(),
                    result.rawEntities(), result.normalizedTags());
            int codePoints = text.codePointCount(0, text.length());
            for (var entity : attributes.rawEntities()) {
                if (entity.end() > codePoints || !text.substring(text.offsetByCodePoints(0, entity.start()),
                        text.offsetByCodePoints(0, entity.end())).equals(entity.text()))
                    throw new AiInferenceException("Entity span does not match source text");
            }
            return Optional.of(attributes);
        } catch (RestClientResponseException e) {
            throw new AiInferenceException("Text inference failed: HTTP " + e.getStatusCode().value(), e);
        } catch (AiInferenceException e) { throw e;
        } catch (RuntimeException e) { throw new AiInferenceException("Text inference response failed validation", e); }
    }

    @Override
    public Optional<EmbeddingResult> embedImage(byte[] image, String contentType) {
        if (image == null || image.length == 0 || image.length > 10L * 1024 * 1024)
            throw new IllegalArgumentException("Image must be between 1 byte and 10MiB");
        if (!List.of("image/jpeg", "image/png", "image/webp").contains(contentType))
            throw new IllegalArgumentException("Unsupported image content type");
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType(contentType));
            ByteArrayResource resource = new ByteArrayResource(image) {
                @Override public String getFilename() { return "image"; }
            };
            MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
            parts.add("file", new HttpEntity<>(resource, headers));
            ImageResponse response = restClient.post().uri("/v1/embeddings/image")
                    .contentType(MediaType.MULTIPART_FORM_DATA).body(parts).retrieve().body(ImageResponse.class);
            if (response == null || !properties.getImageModel().equals(response.model())
                    || !properties.getImageRevision().equals(response.revision())
                    || !properties.getImageEncodingVersion().equals(response.encodingVersion()))
                throw new AiInferenceException("Unexpected image pipeline fingerprint");
            if (response.dimension() != 768 || response.embedding() == null || response.embedding().size() != 768)
                throw new AiInferenceException("Image vector must have 768 dimensions");
            double[] vector = new double[768];
            for (int i = 0; i < vector.length; i++) {
                if (response.embedding().get(i) == null) throw new AiInferenceException("Null image vector component");
                vector[i] = response.embedding().get(i);
            }
            return Optional.of(new EmbeddingResult(response.model(), response.revision(), response.encodingVersion(), vector));
        } catch (RestClientResponseException e) {
            throw new AiInferenceException("Image inference failed: HTTP " + e.getStatusCode().value(), e);
        } catch (AiInferenceException e) { throw e;
        } catch (RuntimeException e) { throw new AiInferenceException("Image inference response failed validation", e); }
    }
    private record TextRequest(List<String> texts) { }
    private record TextResponse(String model, String revision,
            @JsonProperty("schema_version") String schemaVersion,
            @JsonProperty("normalization_version") String normalizationVersion,
            @JsonProperty("input_version") String inputVersion, List<TextResult> results) { }
    private record TextResult(@JsonProperty("raw_entities") List<TextAttributesResult.Entity> rawEntities,
            @JsonProperty("normalized_tags") List<TextAttributesResult.Tag> normalizedTags) { }
    private record ImageResponse(String model, String revision, int dimension,
            @JsonProperty("encoding_version") String encodingVersion, List<Double> embedding) { }
}
