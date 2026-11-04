package com.finders.app.push;

import com.finders.app.push.dto.PushDeviceRegisterRequest;
import com.finders.domain.push.domain.PushPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;

class PushDeviceContractTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @ParameterizedTest
    @EnumSource(PushPlatform.class)
    void acceptsPlatformWithSameFidContract(PushPlatform platform) {
        var request = json.readValue("""
                {"platform":"%s","installationId":"registered-fid"}
                """.formatted(platform.name()), PushDeviceRegisterRequest.class);
        assertThat(request.platform()).isEqualTo(platform);
        assertThat(request.installationId()).isEqualTo("registered-fid");
    }

    @Test void rejectsUnknownPlatform() {
        assertThatThrownBy(() -> json.readValue("""
                {"platform":"UNKNOWN","installationId":"registered-fid"}
                """, PushDeviceRegisterRequest.class)).isInstanceOf(tools.jackson.core.JacksonException.class);
    }
}
