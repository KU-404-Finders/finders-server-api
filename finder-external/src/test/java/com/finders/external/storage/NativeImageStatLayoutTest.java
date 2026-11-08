package com.finders.external.storage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NativeImageStatLayoutTest {
    @Test
    void linuxStatxMatchesFixedUapiSizeAndInterpretedOffsets() {
        class Layout extends LinuxAnchoredImageReader.LinuxStatx {
            int offset(String field) { return fieldOffset(field); }
        }
        Layout layout = new Layout();
        assertThat(layout.size()).isEqualTo(256);
        assertThat(layout.offset("mask")).isEqualTo(0);
        assertThat(layout.offset("mode")).isEqualTo(28);
        assertThat(layout.offset("size")).isEqualTo(40);
        assertThat(layout.offset("tail")).isEqualTo(64);
    }
}
