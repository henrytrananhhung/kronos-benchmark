package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChangedLoginTest {

    @ParameterizedTest
    @CsvSource({
        "Bearer abcXYZ019z, Bearer bcdYZA120a",
        "Basic dTE6cHc=, Basic eUF7dId=",
        // Only the signature: the user in the middle part stays readable.
        "Bearer eyJh.eyJz.AbC-9_z, Bearer eyJh.eyJz.BcD-0_a",
        "eyJh.eyJz.AbC, eyJh.eyJz.BcD",
        "session=a1; theme=dark, tfttjpo=b2; uifnf=ebsl",
        "1001, 2112"})
    @DisplayName("the value is changed, and the scheme and the content of a signed token stay")
    void changes(String login, String expected) {
        assertThat(ChangedLogin.of(Map.of("Authorization", login))).isEqualTo(Map.of("Authorization", expected));
    }
}
