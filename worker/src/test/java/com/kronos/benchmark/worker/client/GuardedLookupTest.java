package com.kronos.benchmark.worker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.validator.TargetPolicy;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolver.LookupPolicy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GuardedLookupTest {

    private static final LookupPolicy ANY = LookupPolicy.of(LookupPolicy.IPV4 | LookupPolicy.IPV6);

    private String answer = "8.8.8.8";

    @Test
    @DisplayName("a name that changes to a private address after the first lookup is refused")
    void rebinding() throws UnknownHostException {
        InetAddressResolver lookup = GuardedLookup.over(new Names());
        GuardedLookup.guard("https://Rebinding.example.org/app", new TargetPolicy(false));
        assertThat(lookup.lookupByName("rebinding.example.org", ANY)).hasSize(1);

        answer = "10.0.0.1";

        assertThatThrownBy(() -> lookup.lookupByName("rebinding.example.org", ANY))
                .isInstanceOf(UnknownHostException.class).hasMessageContaining("private address");
        assertThat(lookup.lookupByName("another.example.org", ANY)).as("a name nobody guards").hasSize(1);
    }

    /** In a Java process of its own, because the name lookup is the same for the whole process. */
    @Test
    @DisplayName("Java really uses the guarded lookup for a guarded name, here the private address of this computer")
    void installed() throws Exception {
        assertThat(probe("guarded")).contains("points to a");
        assertThat(probe("unguarded")).contains("found");
    }

    private static String probe(String mode) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), Probe.class.getName(), mode,
                InetAddress.getLocalHost().getHostName())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as(output).isZero();
        return output;
    }

    static final class Probe {

        public static void main(String[] arguments) throws Exception {
            String host = arguments[1];
            if (arguments[0].equals("guarded")) {
                GuardedLookup.guard("http://" + host, new TargetPolicy(false));
            }
            try {
                System.out.println("found " + InetAddress.getByName(host));
            } catch (UnknownHostException e) {
                System.out.println(e.getMessage());
            }
        }
    }

    /** A name server whose answer changes. */
    private final class Names implements InetAddressResolver {

        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
            return Stream.of(InetAddress.getByName(answer));
        }

        @Override
        public String lookupByAddress(byte[] address) {
            return "test";
        }
    }
}
