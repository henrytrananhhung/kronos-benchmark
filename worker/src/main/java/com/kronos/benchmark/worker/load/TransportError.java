package com.kronos.benchmark.worker.load;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Why a request got no usable answer at the network level, from the error codes of k6. */
public enum TransportError {
    /** The name of the host was not found in time. */
    DNS,
    /** The connection was refused, reset or could not be opened. */
    CONNECTION,
    TLS,
    /** No connection or no complete answer within the time limit. */
    TIMEOUT,
    OTHER;

    private static final int REQUEST_TIMEOUT = 1050;
    private static final int DIAL_TIMEOUT = 1211;

    /** Empty without an error, and for 4xx and 5xx answers: there the network has worked. */
    static Optional<TransportError> of(int k6Code) {
        if (k6Code == 0 || k6Code >= 1400 && k6Code < 1600) {
            return Optional.empty();
        }
        if (k6Code == REQUEST_TIMEOUT || k6Code == DIAL_TIMEOUT) {
            return Optional.of(TIMEOUT);
        }
        return Optional.of(switch (k6Code / 100) {
            case 11 -> DNS;
            case 12 -> CONNECTION;
            case 13 -> TLS;
            default -> OTHER;
        });
    }

    /** Only the kinds that occurred, warm-up included. */
    static Map<TransportError, Long> count(List<OperationRecord> records) {
        Map<TransportError, Long> counts = new EnumMap<>(TransportError.class);
        records.forEach(record -> of(record.errorCode()).ifPresent(kind -> counts.merge(kind, 1L, Long::sum)));
        return counts;
    }
}
