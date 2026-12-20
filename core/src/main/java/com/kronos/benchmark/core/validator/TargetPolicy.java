package com.kronos.benchmark.core.validator;

import com.kronos.benchmark.core.exception.KronosException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.stream.Stream;

/**
 * Decides which addresses may receive requests and credentials. Link-local addresses, which include cloud metadata
 * services, are never allowed. Private addresses are allowed only for local development. Java and k6 refuse the same
 * ranges, see {@link #blockedRanges}.
 */
public final class TargetPolicy {

    /** Addresses that no application can have: metadata services, unspecified, multicast, and reserved ranges. */
    private static final List<AddressRange> NEVER = ranges(
            "0.0.0.0/8", "169.254.0.0/16", "192.0.0.0/24", "224.0.0.0/4", "240.0.0.0/4",
            "::/128", "fe80::/10", "ff00::/8", "fd00:ec2::254/128", "fd20:ce::254/128",
            // IPv6 addresses that carry an IPv4 address, which could be one of the others: translated, NAT64, Teredo, 6to4.
            "::ffff:0:0:0/96", "64:ff9b::/96", "64:ff9b:1::/48", "2001::/32", "2002::/16");

    /** Loopback, private networks, carrier-grade NAT, and ranges for tests and documentation. */
    private static final List<AddressRange> PRIVATE = ranges(
            "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8", "172.16.0.0/12", "192.0.2.0/24", "192.168.0.0/16",
            "198.18.0.0/15", "198.51.100.0/24", "203.0.113.0/24",
            "::/96", "100::/64", "2001:db8::/32", "fc00::/7", "fec0::/10");

    private final boolean allowPrivateAddresses;
    private final boolean requireHttps;

    public TargetPolicy(boolean allowPrivateAddresses) {
        this(allowPrivateAddresses, false);
    }

    /** @param requireHttps allow only HTTPS on port 443, as in a shared deployment */
    public TargetPolicy(boolean allowPrivateAddresses, boolean requireHttps) {
        this.allowPrivateAddresses = allowPrivateAddresses;
        this.requireHttps = requireHttps;
    }

    /** Checks the form of the address, resolves the host and checks all of its addresses. */
    public void check(String baseUrl) {
        TargetOrigin origin = TargetOrigin.of(baseUrl).orElseThrow(
                () -> new KronosException("The address " + baseUrl + " has no valid host name"));
        if (requireHttps && !origin.isStandardHttps()) {
            throw new KronosException("The address " + baseUrl + " is not allowed. "
                    + "Only https:// on port 443 can be benchmarked here");
        }
        try {
            check(origin.host(), InetAddress.getAllByName(origin.host()));
        } catch (UnknownHostException e) {
            throw new KronosException("The host " + origin.host() + " cannot be found", e);
        }
    }

    /** One address that is not allowed refuses the host. */
    public void check(String host, InetAddress... addresses) {
        for (InetAddress address : addresses) {
            if (NEVER.stream().anyMatch(range -> range.contains(address))) {
                throw new KronosException("The host " + host + " points to an address that is never allowed");
            }
            if (!allowPrivateAddresses && PRIVATE.stream().anyMatch(range -> range.contains(address))) {
                throw new KronosException("The host " + host + " points to a private address. "
                        + "Allow private targets only for local development");
            }
        }
    }

    /** The refused ranges for k6, which checks the address of every connection that it opens. */
    public List<String> blockedRanges() {
        return Stream.concat(NEVER.stream(), allowPrivateAddresses ? Stream.empty() : PRIVATE.stream())
                .map(AddressRange::toString)
                .toList();
    }

    private static List<AddressRange> ranges(String... ranges) {
        return Stream.of(ranges).map(AddressRange::of).toList();
    }
}
