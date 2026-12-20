package com.kronos.benchmark.worker.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TransportErrorTest {

    @ParameterizedTest
    @CsvSource({"1000, OTHER", "1050, TIMEOUT", "1101, DNS", "1211, TIMEOUT", "1212, CONNECTION", "1220, CONNECTION",
        "1310, TLS", "1600, OTHER"})
    @DisplayName("the error codes of k6 are grouped by what went wrong")
    void kinds(int code, TransportError expected) {
        assertThat(TransportError.of(code)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({"0", "1409", "1503"})
    @DisplayName("an HTTP answer is no transport error, whatever its status")
    void answered(int code) {
        assertThat(TransportError.of(code)).isEmpty();
    }

    @Test
    @DisplayName("only the kinds that occurred are counted")
    void count() {
        List<OperationRecord> records = IntStream.of(0, 1050, 1409, 1050, 1220)
                .mapToObj(code -> new OperationRecord(0, 1, 2, 0, Outcome.TECHNICAL_ERROR, null, 1, null, code)).toList();

        assertThat(TransportError.count(records))
                .isEqualTo(Map.of(TransportError.TIMEOUT, 2L, TransportError.CONNECTION, 1L));
    }
}
