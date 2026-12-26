package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import Gatekeeper.Smart_gateway_service.Exception.BackendConnectionException;
import Gatekeeper.Smart_gateway_service.Exception.BackendDestinationRejectedException;
import Gatekeeper.Smart_gateway_service.Exception.BackendTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.URI;
import java.net.InetAddress;
import java.net.UnknownHostException;
import javax.net.ssl.SSLContext;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.client5.http.ssl.DefaultHostnameVerifier;
import org.apache.hc.core5.util.Timeout;

@Service
public class BackendForwardingService {
    private static final Set<String> HOP_BY_HOP = Set.of("connection", "keep-alive", "proxy-authenticate",
            "proxy-authorization", "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length");
    private static final Set<String> SENSITIVE = Set.of("authorization", "cookie", "set-cookie", "www-authenticate", "x-api-key", "x-auth-token");
    private final BackendDestinationPolicy destinationPolicy;
    private final SSLContext sslContext;

    @Autowired
    public BackendForwardingService(BackendDestinationPolicy destinationPolicy) {
        this(destinationPolicy, defaultSslContext());
    }

    BackendForwardingService(BackendDestinationPolicy destinationPolicy, SSLContext sslContext) {
        this.destinationPolicy = destinationPolicy;
        this.sslContext = sslContext;
    }

    public ResponseEntity<byte[]> forward(ApiRouteConfiguration route, String method, String requestPath,
                                          String rawQuery, HttpHeaders incomingHeaders, byte[] requestBody) {
        URI target = buildTarget(route, requestPath, rawQuery);
        BackendDestinationPolicy.ValidatedDestination pinned = destinationPolicy.resolveAndValidate(target);
        HttpHeaders headers = filteredRequestHeaders(incomingHeaders);
        applyHeaderRules(headers, route.headerRules());
        removeUnsafeHeaders(headers);

        try {
            DnsResolver pinnedResolver = new DnsResolver() {
                @Override public InetAddress[] resolve(String host) throws UnknownHostException {
                    if (!host.equalsIgnoreCase(pinned.host())) throw new UnknownHostException();
                    return pinned.addresses();
                }
                @Override public String resolveCanonicalHostname(String host) throws UnknownHostException {
                    if (!host.equalsIgnoreCase(pinned.host())) throw new UnknownHostException();
                    return pinned.host();
                }
            };
            var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                    .setDnsResolver(pinnedResolver)
                    .setDefaultConnectionConfig(ConnectionConfig.custom()
                            .setConnectTimeout(Timeout.ofMilliseconds(route.responseTimeoutMs())).build())
                    .setTlsSocketStrategy(ClientTlsStrategyBuilder.create().setSslContext(sslContext)
                            .setHostnameVerifier(new DefaultHostnameVerifier()).buildClassic())
                    .build();
            try (CloseableHttpClient httpClient = HttpClients.custom().setConnectionManager(connectionManager)
                    .disableRedirectHandling().build()) {
                HttpComponentsClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory(httpClient);
                requestFactory.setReadTimeout(Duration.ofMillis(route.responseTimeoutMs()));
                requestFactory.setConnectionRequestTimeout(Duration.ofMillis(route.responseTimeoutMs()));
                RestClient client = RestClient.builder().requestFactory(requestFactory).build();
                return client.method(HttpMethod.valueOf(method.toUpperCase(Locale.ROOT))).uri(target)
                    .headers(outgoing -> outgoing.addAll(headers))
                    .body(requestBody == null ? new byte[0] : requestBody)
                    .exchange((request, response) -> {
                        HttpHeaders responseHeaders = filteredResponseHeaders(response.getHeaders());
                        sanitizeRedirectLocation(responseHeaders, target, response.getStatusCode().is3xxRedirection());
                        byte[] responseBody;
                        try { responseBody = response.getBody().readAllBytes(); }
                        catch (IOException exception) {
                            if (isTimeout(exception)) throw new BackendTimeoutException(exception);
                            throw new BackendConnectionException(exception);
                        }
                        return ResponseEntity.status(response.getStatusCode()).headers(responseHeaders).body(responseBody);
                    });
            }
        } catch (RestClientException exception) {
            if (isTimeout(exception)) throw new BackendTimeoutException(exception);
            throw new BackendConnectionException(exception);
        } catch (IOException exception) {
            if (isTimeout(exception)) throw new BackendTimeoutException(exception);
            throw new BackendConnectionException(exception);
        }
    }

    private static SSLContext defaultSslContext() {
        try { return SSLContext.getDefault(); }
        catch (java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException("Default TLS is unavailable", failure); }
    }

    private static URI buildTarget(ApiRouteConfiguration route, String requestPath, String rawQuery) {
        final URI base;
        try { base = URI.create(route.targetBaseUrl()); }
        catch (IllegalArgumentException invalid) { throw new BackendDestinationRejectedException(invalid); }
        if (!base.isAbsolute() || base.getHost() == null || base.getRawUserInfo() != null || base.getRawQuery() != null || base.getRawFragment() != null
                || !("http".equalsIgnoreCase(base.getScheme()) || "https".equalsIgnoreCase(base.getScheme()))) {
            throw new BackendDestinationRejectedException();
        }
        List<String> pathSegments = new ArrayList<>();
        addPath(pathSegments, base.getRawPath());
        addPath(pathSegments, route.targetPathPrefix());
        addPath(pathSegments, requestPath);
        String path = "/" + String.join("/", pathSegments);
        String query = rawQuery == null || rawQuery.isBlank() ? "" : "?" + rawQuery;
        try { return URI.create(base.getScheme() + "://" + base.getRawAuthority() + path + query); }
        catch (IllegalArgumentException invalid) { throw new BackendDestinationRejectedException(invalid); }
    }

    private static void addPath(List<String> parts, String value) {
        if (value == null || value.isBlank() || "/".equals(value)) return;
        String normalized = value;
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        while (normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        if (!normalized.isEmpty()) parts.add(normalized);
    }

    private static HttpHeaders filteredRequestHeaders(HttpHeaders source) {
        HttpHeaders result = new HttpHeaders();
        Set<String> connectionTokens = connectionTokens(source);
        source.forEach((name, values) -> {
            String key = name.toLowerCase(Locale.ROOT);
            if (!HOP_BY_HOP.contains(key) && !SENSITIVE.contains(key) && !connectionTokens.contains(key)) {
                result.put(name, new ArrayList<>(values));
            }
        });
        return result;
    }

    private static HttpHeaders filteredResponseHeaders(HttpHeaders source) {
        HttpHeaders result = new HttpHeaders();
        Set<String> connectionTokens = connectionTokens(source);
        source.forEach((name, values) -> {
            String key = name.toLowerCase(Locale.ROOT);
            if (!HOP_BY_HOP.contains(key) && !SENSITIVE.contains(key) && !connectionTokens.contains(key)) {
                result.put(name, new ArrayList<>(values));
            }
        });
        return result;
    }

    private void sanitizeRedirectLocation(HttpHeaders headers, URI target, boolean redirect) {
        if (!redirect || headers.getFirst(HttpHeaders.LOCATION) == null) return;
        List<String> permitted = headers.getOrEmpty(HttpHeaders.LOCATION).stream().filter(value -> {
            try {
                destinationPolicy.validate(target.resolve(URI.create(value)));
                return true;
            } catch (IllegalArgumentException | BackendDestinationRejectedException rejected) {
                return false;
            }
        }).toList();
        if (permitted.isEmpty()) headers.remove(HttpHeaders.LOCATION);
        else headers.put(HttpHeaders.LOCATION, new ArrayList<>(permitted));
    }

    private static Set<String> connectionTokens(HttpHeaders headers) {
        Set<String> result = new HashSet<>();
        headers.getOrEmpty(HttpHeaders.CONNECTION).forEach(value -> {
            for (String token : value.split(",")) result.add(token.trim().toLowerCase(Locale.ROOT));
        });
        return result;
    }

    private static void applyHeaderRules(HttpHeaders headers, List<HeaderRuleConfiguration> rules) {
        if (rules == null) return;
        rules.stream().sorted(java.util.Comparator.comparingInt(HeaderRuleConfiguration::executionOrder)).forEach(rule -> {
            if (rule == null || rule.headerName() == null) return;
            if ("ADD".equals(rule.operation())) headers.add(rule.headerName(), rule.headerValue());
            else if ("REMOVE".equals(rule.operation())) headers.remove(rule.headerName());
        });
    }

    private static void removeUnsafeHeaders(HttpHeaders headers) {
        Set<String> connectionTokens = connectionTokens(headers);
        List<String> remove = new ArrayList<>();
        headers.forEach((name, values) -> {
            String key = name.toLowerCase(Locale.ROOT);
            if (HOP_BY_HOP.contains(key) || SENSITIVE.contains(key) || connectionTokens.contains(key)) remove.add(name);
        });
        remove.forEach(headers::remove);
    }

    private static boolean isTimeout(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof java.net.http.HttpTimeoutException || current instanceof java.net.SocketTimeoutException
                    || current instanceof java.util.concurrent.TimeoutException) return true;
        }
        return false;
    }
}
