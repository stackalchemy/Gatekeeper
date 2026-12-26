package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties;
import Gatekeeper.Smart_gateway_service.Exception.BackendDestinationRejectedException;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@Component
public class BackendDestinationPolicy {
    private static final Set<String> METADATA_HOSTS = Set.of("metadata.google.internal", "metadata.azure.internal",
            "instance-data.ec2.internal");
    private static final Set<String> METADATA_ADDRESSES = Set.of("169.254.169.254", "100.100.100.200", "fd00:ec2::254");

    private final Set<String> allowedHostPorts;
    private final boolean allowLocalAddresses;
    private final DestinationAddressResolver resolver;

    public BackendDestinationPolicy(BackendDestinationProperties properties, DestinationAddressResolver resolver) {
        this.allowedHostPorts = parseAllowedDestinations(properties.allowedDestinations());
        this.allowLocalAddresses = properties.allowLocalAddresses();
        this.resolver = resolver;
    }

    public void validate(URI target) {
        resolveAndValidate(target);
    }

    /** Returns the exact DNS answers that passed policy so the transport can use only these addresses. */
    public ValidatedDestination resolveAndValidate(URI target) {
        if (target == null || !target.isAbsolute() || target.getHost() == null || target.getRawUserInfo() != null
                || target.getRawFragment() != null
                || !("http".equalsIgnoreCase(target.getScheme()) || "https".equalsIgnoreCase(target.getScheme()))) {
            throw new BackendDestinationRejectedException();
        }
        String host = normalizeHost(target.getHost());
        int port = target.getPort() < 0 ? ("https".equalsIgnoreCase(target.getScheme()) ? 443 : 80) : target.getPort();
        if (port < 1 || port > 65535 || !allowedHostPorts.contains(key(host, port)) || METADATA_HOSTS.contains(host)) {
            throw new BackendDestinationRejectedException();
        }
        final InetAddress[] addresses;
        try {
            addresses = resolver.resolve(target.getHost());
        } catch (UnknownHostException | RuntimeException failure) {
            throw new BackendDestinationRejectedException(failure);
        }
        if (addresses == null || addresses.length == 0) throw new BackendDestinationRejectedException();
        for (InetAddress address : addresses) {
            if (address == null || isMetadataAddress(address) || (!allowLocalAddresses && isNonPublic(address))) {
                throw new BackendDestinationRejectedException();
            }
        }
        return new ValidatedDestination(target.getHost(), addresses.clone());
    }

    public record ValidatedDestination(String host, InetAddress[] addresses) {
        public ValidatedDestination {
            addresses = addresses.clone();
        }
        @Override public InetAddress[] addresses() { return addresses.clone(); }
    }

    private static Set<String> parseAllowedDestinations(Iterable<String> destinations) {
        Set<String> result = new HashSet<>();
        if (destinations == null) return Set.of();
        for (String destination : destinations) {
            if (destination == null || destination.isBlank()) continue;
            try {
                URI parsed = URI.create("http://" + destination.trim());
                if (parsed.getHost() == null || parsed.getPort() < 1 || parsed.getPort() > 65535
                        || parsed.getRawUserInfo() != null || (parsed.getRawPath() != null && !parsed.getRawPath().isEmpty())
                        || parsed.getRawQuery() != null || parsed.getRawFragment() != null) {
                    throw new IllegalArgumentException("Invalid configured backend destination");
                }
                result.add(key(normalizeHost(parsed.getHost()), parsed.getPort()));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Configured backend destination entries must be host:port values", invalid);
            }
        }
        return Set.copyOf(result);
    }

    private static String key(String host, int port) { return host + ":" + port; }
    private static String normalizeHost(String host) { return host.toLowerCase(Locale.ROOT).replaceFirst("\\.$", ""); }

    private static boolean isMetadataAddress(InetAddress address) {
        String text = address.getHostAddress().toLowerCase(Locale.ROOT);
        if (METADATA_ADDRESSES.contains(text)) return true;
        byte[] bytes = address.getAddress();
        return address instanceof Inet6Address && bytes.length == 16
                && (bytes[0] & 0xff) == 0xfd && (bytes[1] & 0xff) == 0x00
                && (bytes[2] & 0xff) == 0x0e && (bytes[3] & 0xff) == 0xc2;
    }

    private static boolean isNonPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return true;
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address && bytes.length == 4) {
            int a = bytes[0] & 0xff, b = bytes[1] & 0xff;
            return a == 0 || a == 10 || a == 127 || (a == 100 && b >= 64 && b <= 127)
                    || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168);
        }
        if (address instanceof Inet6Address && bytes.length == 16) return (bytes[0] & 0xfe) == 0xfc;
        return false;
    }
}
