package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TargetPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"http://169.254.169.254", "http://[fe80::1]", "http://0.0.0.0", "http://[::ffff:169.254.169.254]",
            "http://0.1.2.3", "http://192.0.0.192", "http://224.0.0.1", "http://240.0.0.1", "http://255.255.255.255",
            "http://[fd00:ec2::254]", "http://[fd20:ce::254]", "http://[64:ff9b::a9fe:a9fe]", "http://[2002:a9fe:a9fe::1]",
            "http://[ff02::1]"})
    void metadataAndLinkLocalAddressesAreNeverAllowed(String url) {
        assertThatThrownBy(() -> new TargetPolicy(true).check(url)).isInstanceOf(KronosException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1:8080", "http://10.1.2.3", "http://192.168.1.1", "http://172.18.0.2", "http://[fd00::1]",
            "http://100.64.0.1", "http://198.18.0.1", "http://[::1]", "http://[::ffff:10.1.2.3]"})
    void privateAddressesNeedLocalMode(String url) {
        assertThatThrownBy(() -> new TargetPolicy(false).check(url)).hasMessageContaining("private");
        assertThatCode(() -> new TargetPolicy(true).check(url)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://8.8.8.8", "https://[2001:4860:4860::8888]/app",
            "https://100.63.255.255", "https://100.128.0.1", "https://172.32.0.1", "https://198.20.0.1"})
    void publicAddressesAreAllowed(String url) {
        assertThatCode(() -> new TargetPolicy(false).check(url)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://8.8.8.8", "https://8.8.8.8:8443", "http://8.8.8.8:443"})
    void aSharedDeploymentAllowsOnlyHttpsOnPort443(String url) {
        assertThatThrownBy(() -> new TargetPolicy(false, true).check(url)).hasMessageContaining("https://");
        assertThatCode(() -> new TargetPolicy(false, true).check("https://8.8.8.8:443/app")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://parking.example.org@8.8.8.8", "https://parking.example.org\\@8.8.8.8", "ftp://8.8.8.8", "https:///app"})
    void anAddressThatCouldBeReadInTwoWaysIsRefused(String url) {
        assertThatThrownBy(() -> new TargetPolicy(true).check(url)).hasMessageContaining("no valid host name");
    }

    @Test
    void k6GetsThePrivateRangesOnlyWhenTheyAreRefused() {
        assertThat(new TargetPolicy(false).blockedRanges()).contains("169.254.0.0/16", "10.0.0.0/8", "100.64.0.0/10");
        assertThat(new TargetPolicy(true).blockedRanges()).contains("169.254.0.0/16").doesNotContain("10.0.0.0/8");
    }

    @Test
    void basesOfOneServerHaveTheSameOrigin() {
        assertThat(TargetOrigin.of("https://Parking.Example.org/app")).hasToString("Optional[https://parking.example.org]")
                .isEqualTo(TargetOrigin.of("https://parking.example.org:443"))
                .isNotEqualTo(TargetOrigin.of("https://parking.example.org:8443"))
                .isNotEqualTo(TargetOrigin.of("http://parking.example.org"));
    }
}
