package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.validator.TargetOrigin;
import com.kronos.benchmark.core.validator.TargetPolicy;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Checks the addresses of a target every time Java looks up its host name, so a name that changes after the first check
 * (DNS rebinding) cannot lead requests or the management key to an address that is not allowed. The name is not fixed to
 * one address, because that would change how the load of a target is spread. k6 does the same with its blocked ranges.
 *
 * <p>Java finds this class through {@code META-INF/services}. Host names that nobody guards are looked up as usual.
 */
public final class GuardedLookup extends InetAddressResolverProvider {

    private static final Map<String, TargetPolicy> GUARDED = new ConcurrentHashMap<>();

    /** From now on, every lookup of the host in this address has to agree with the policy. */
    public static void guard(String baseUrl, TargetPolicy policy) {
        TargetOrigin.of(baseUrl).ifPresent(origin -> GUARDED.put(origin.host(), policy));
    }

    @Override
    public InetAddressResolver get(Configuration configuration) {
        return over(configuration.builtinResolver());
    }

    static InetAddressResolver over(InetAddressResolver system) {
        return new Guard(system);
    }

    @Override
    public String name() {
        return "kronos-guarded-lookup";
    }

    private record Guard(InetAddressResolver system) implements InetAddressResolver {

        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy wanted) throws UnknownHostException {
            TargetPolicy policy = GUARDED.get(host.toLowerCase(Locale.ROOT));
            if (policy == null) {
                return system.lookupByName(host, wanted);
            }
            InetAddress[] addresses = system.lookupByName(host, wanted).toArray(InetAddress[]::new);
            try {
                policy.check(host, addresses);
            } catch (KronosException e) {
                throw new UnknownHostException(e.getMessage());
            }
            return Stream.of(addresses);
        }

        @Override
        public String lookupByAddress(byte[] address) throws UnknownHostException {
            return system.lookupByAddress(address);
        }
    }
}
