package com.kronos.benchmark.core.validator;

import com.kronos.benchmark.core.exception.KronosException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/**
 * Decides which addresses may receive requests and credentials. Link-local addresses, which include cloud metadata
 * services, are never allowed. Private addresses are allowed only for local development.
 */
public final class TargetPolicy {

    private final boolean allowPrivateAddresses;

    public TargetPolicy(boolean allowPrivateAddresses) {
        this.allowPrivateAddresses = allowPrivateAddresses;
    }

    /** Resolves the host and checks all of its addresses. */
    public void check(String baseUrl) {
        String host = URI.create(baseUrl).getHost();
        if (host == null) {
            throw new KronosException("The address " + baseUrl + " has no valid host name");
        }
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new KronosException("The host " + host + " cannot be found", e);
        }
        for (InetAddress address : addresses) {
            check(host, address);
        }
    }

    void check(String host, InetAddress address) {
        if (address.isLinkLocalAddress() || address.isAnyLocalAddress() || address.isMulticastAddress()) {
            throw new KronosException("The host " + host + " points to an address that is never allowed");
        }
        boolean uniqueLocal = address instanceof Inet6Address && (address.getAddress()[0] & 0xFE) == 0xFC;
        boolean privateAddress = address.isLoopbackAddress() || address.isSiteLocalAddress() || uniqueLocal;
        if (privateAddress && !allowPrivateAddresses) {
            throw new KronosException("The host " + host + " points to a private address. "
                    + "Allow private targets only for local development");
        }
    }
}
