package com.kronos.benchmark.core.validator;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** A range of IP addresses in CIDR form, for example 10.0.0.0/8. */
record AddressRange(String text, InetAddress first, int prefix) {

    static AddressRange of(String text) {
        int slash = text.indexOf('/');
        try {
            // A literal address, so nothing is looked up.
            return new AddressRange(text, InetAddress.getByName(text.substring(0, slash)),
                    Integer.parseInt(text.substring(slash + 1)));
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** Java turns an IPv4-mapped IPv6 address into an IPv4 address, so it is compared with the IPv4 ranges. */
    boolean contains(InetAddress address) {
        byte[] wanted = first.getAddress();
        byte[] given = address.getAddress();
        if (wanted.length != given.length) {
            return false;
        }
        for (int bit = 0; bit < prefix; bit++) {
            int mask = 0x80 >> (bit % 8);
            if ((wanted[bit / 8] & mask) != (given[bit / 8] & mask)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return text;
    }
}
