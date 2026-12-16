package com.kronos.benchmark.core.model.run;

/**
 * A saved management key together with the address it was entered for. With another address it is worthless, so nobody
 * can obtain a key by changing the address of an application.
 */
public record StoredKey(String baseUrl, String key) {

    public boolean isFor(String address) {
        return baseUrl.equals(address);
    }

    @Override
    public String toString() {
        return "StoredKey[baseUrl=" + baseUrl + ", key=hidden]";
    }
}
