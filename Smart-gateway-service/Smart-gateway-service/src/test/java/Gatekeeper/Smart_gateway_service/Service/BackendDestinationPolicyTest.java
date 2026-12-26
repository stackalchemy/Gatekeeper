package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties;
import Gatekeeper.Smart_gateway_service.Exception.BackendDestinationRejectedException;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackendDestinationPolicyTest {
    @Test
    void allowsExplicitLocalBackendOnlyWhenLocalAddressesAreEnabled() throws Exception {
        var allowLocal = policy(List.of("127.0.0.1:8088"), true, host -> new InetAddress[]{InetAddress.getByName(host)});
        assertThatCode(() -> allowLocal.validate(URI.create("http://127.0.0.1:8088/api"))).doesNotThrowAnyException();

        var denyLocal = policy(List.of("127.0.0.1:8088"), false, host -> new InetAddress[]{InetAddress.getByName(host)});
        assertThatThrownBy(() -> denyLocal.validate(URI.create("http://127.0.0.1:8088/api")))
                .isInstanceOf(BackendDestinationRejectedException.class);
    }

    @Test
    void allowsExactApprovedHostnameAndPort() throws Exception {
        var policy = policy(List.of("backend.example.test:8443"), false,
                host -> new InetAddress[]{InetAddress.getByAddress(new byte[]{8, 8, 8, 8})});
        assertThatCode(() -> policy.validate(URI.create("https://backend.example.test:8443/v1"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.validate(URI.create("https://backend.example.test:443/v1")))
                .isInstanceOf(BackendDestinationRejectedException.class);
    }

    @Test
    void rejectsUnapprovedHostnameWithoutResolvingIt() {
        var policy = policy(List.of("approved.example.test:443"), false, host -> {
            throw new AssertionError("Unapproved hostname should be rejected before DNS resolution");
        });
        assertThatThrownBy(() -> policy.validate(URI.create("https://unapproved.example.test/v1")))
                .isInstanceOf(BackendDestinationRejectedException.class);
    }

    @Test
    void rejectsPrivateAndLinkLocalByDefaultAndAlwaysRejectsMetadata() throws Exception {
        for (String ip : List.of("10.2.3.4", "169.254.12.10")) {
            var policy = policy(List.of(ip + ":8080"), false, host -> new InetAddress[]{InetAddress.getByName(host)});
            assertThatThrownBy(() -> policy.validate(URI.create("http://" + ip + ":8080/")))
                    .as("prohibited destination %s", ip).isInstanceOf(BackendDestinationRejectedException.class);
        }
        for (String ip : List.of("169.254.169.254", "100.100.100.200")) {
            var policy = policy(List.of(ip + ":8080"), true, host -> new InetAddress[]{InetAddress.getByName(host)});
            assertThatThrownBy(() -> policy.validate(URI.create("http://" + ip + ":8080/")))
                    .as("metadata destination %s", ip).isInstanceOf(BackendDestinationRejectedException.class);
        }
    }

    @Test
    void rejectsHostnameThatResolvesToProhibitedAddress() throws Exception {
        var policy = policy(List.of("backend.example.test:8080"), false,
                host -> new InetAddress[]{InetAddress.getByName("127.0.0.1")});
        assertThatThrownBy(() -> policy.validate(URI.create("http://backend.example.test:8080/")))
                .isInstanceOf(BackendDestinationRejectedException.class);
    }

    @Test
    void rejectsMixedApprovedAndProhibitedDnsAnswers() throws Exception {
        var policy = policy(List.of("backend.example.test:8080"), false,
                host -> new InetAddress[]{InetAddress.getByAddress(new byte[]{8, 8, 8, 8}), InetAddress.getByName("127.0.0.1")});
        assertThatThrownBy(() -> policy.resolveAndValidate(URI.create("http://backend.example.test:8080/")))
                .isInstanceOf(BackendDestinationRejectedException.class);
    }

    @Test
    void rejectsDnsResolutionFailureWithoutExposingTheHost() {
        var policy = policy(List.of("backend.example.test:8080"), false,
                host -> { throw new UnknownHostException(host); });
        assertThatThrownBy(() -> policy.validate(URI.create("http://backend.example.test:8080/")))
                .isInstanceOf(BackendDestinationRejectedException.class)
                .hasMessage("Backend destination is not approved");
    }

    private static BackendDestinationPolicy policy(List<String> allowlist, boolean allowLocal,
                                                   DestinationAddressResolver resolver) {
        return new BackendDestinationPolicy(new BackendDestinationProperties(allowlist, allowLocal), resolver);
    }
}
