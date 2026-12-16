package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TargetPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"http://169.254.169.254", "http://[fe80::1]", "http://0.0.0.0", "http://[::ffff:169.254.169.254]"})
    void metadataAndLinkLocalAddressesAreNeverAllowed(String url) {
        assertThatThrownBy(() -> new TargetPolicy(true).check(url)).isInstanceOf(KronosException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1:8080", "http://10.1.2.3", "http://192.168.1.1", "http://172.18.0.2", "http://[fd00::1]"})
    void privateAddressesNeedLocalMode(String url) {
        assertThatThrownBy(() -> new TargetPolicy(false).check(url)).hasMessageContaining("private");
        assertThatCode(() -> new TargetPolicy(true).check(url)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://8.8.8.8", "https://[2001:4860:4860::8888]/app"})
    void publicAddressesAreAllowed(String url) {
        assertThatCode(() -> new TargetPolicy(false).check(url)).doesNotThrowAnyException();
    }
}
