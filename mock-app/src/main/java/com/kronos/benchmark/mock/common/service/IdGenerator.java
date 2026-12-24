package com.kronos.benchmark.mock.common.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

@Component
public class IdGenerator {

    private final SecureRandom random = new SecureRandom();
    private final AtomicLong sequence = new AtomicLong(1000);

    public long next() {
        return sequence.incrementAndGet();
    }

    /** An opaque login token with 256 random bits. */
    public String token() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
