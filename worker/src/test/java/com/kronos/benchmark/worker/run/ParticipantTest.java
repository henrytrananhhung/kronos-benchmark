package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.validator.TargetPolicy;
import com.kronos.benchmark.worker.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ParticipantTest {

    @Test
    @DisplayName("a private address is refused with its reason, not as a host that cannot be found")
    void privateAddress() {
        assertThatThrownBy(() -> Participant.connect(TestData.configuration("standard-seed", "http://localhost:8080"),
                TestData.key(), new TargetPolicy(false)))
                .hasMessageContaining("points to a private address");
    }
}
