package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Controller.GatewayController;
import Gatekeeper.Smart_gateway_service.Controller.GatewayExceptionHandler;
import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import Gatekeeper.Smart_gateway_service.Exception.BackendConnectionException;
import Gatekeeper.Smart_gateway_service.Exception.BackendDestinationRejectedException;
import Gatekeeper.Smart_gateway_service.Exception.BackendTimeoutException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsServer;
import com.sun.net.httpserver.HttpsConfigurator;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackendForwardingServiceTest {
    private final BackendForwardingService forwarding = new BackendForwardingService(policyFor("http://127.0.0.1:1"));

    @Test
    void forwardsGetQueryAndPropagatesStatusAndSafeResponseHeaders() throws Exception {
        try (Backend backend = new Backend(201, "accepted", 0)) {
            backend.start();
            ResponseEntity<byte[]> response = forward(route(backend.url(), 1000), "GET", "/api/echo", "q=a%20b&n=2", new HttpHeaders(), null);
            assertThat(response.getStatusCode().value()).isEqualTo(201);
            assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("accepted");
            assertThat(response.getHeaders().getFirst("X-Backend")).isEqualTo("mock");
            assertThat(response.getHeaders().get("Set-Cookie")).isNull();
            assertThat(response.getHeaders().get("Connection")).isNull();
            assertThat(response.getHeaders().get("X-Internal")).isNull();
            assertThat(backend.requests).contains("GET /base/gw/api/echo?q=a%20b&n=2");
        }
    }

    @Test
    void forwardsPostBodyAndConfiguredHeaderRules() throws Exception {
        try (Backend backend = new Backend(200, "ok", 0)) {
            backend.start();
            HttpHeaders headers = new HttpHeaders();
            headers.add("X-Client", "visible");
            var route = route(backend.url(), 1000, List.of(new HeaderRuleConfiguration(1, "ADD", "X-Policy", "applied")));
            ResponseEntity<byte[]> response = forward(route, "POST", "/api/echo", null, headers, "payload".getBytes(StandardCharsets.UTF_8));
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            assertThat(backend.requests).anyMatch(value -> value.contains("POST /base/gw/api/echo") && value.endsWith("payload"));
            assertThat(backend.requestHeaders.get().getFirst("X-Policy")).isEqualTo("applied");
            assertThat(backend.requestHeaders.get().getFirst("X-Client")).isEqualTo("visible");
        }
    }

    @Test
    void forwardsPutAndDeleteMethods() throws Exception {
        try (Backend backend = new Backend(204, "", 0)) {
            backend.start();
            forward(route(backend.url(), 1000), "PUT", "/api/echo", null, new HttpHeaders(), "put".getBytes(StandardCharsets.UTF_8));
            forward(route(backend.url(), 1000), "DELETE", "/api/echo", null, new HttpHeaders(), null);
            assertThat(backend.requests).anyMatch(value -> value.startsWith("PUT /base/gw/api/echo"));
            assertThat(backend.requests).anyMatch(value -> value.startsWith("DELETE /base/gw/api/echo"));
        }
    }

    @Test
    void supportsOptionsAndHeadWithoutChangingTheirMethods() throws Exception {
        try (Backend backend = new Backend(204, "", 0)) {
            backend.start();
            forward(route(backend.url(), 1000), "OPTIONS", "/api/echo", null, new HttpHeaders(), null);
            forward(route(backend.url(), 1000), "HEAD", "/api/echo", null, new HttpHeaders(), null);
            assertThat(backend.requests).anyMatch(value -> value.startsWith("OPTIONS /base/gw/api/echo"));
            assertThat(backend.requests).anyMatch(value -> value.startsWith("HEAD /base/gw/api/echo"));
        }
    }

    @Test
    void rejectsUnsafeBackendTargetUrlsWithoutEchoingTheTarget() {
        for (String target : List.of("http://user:password@backend.test", "http://backend.test/path?token=secret", "ftp://backend.test")) {
            assertThatThrownBy(() -> forward(route(target, 1000), "GET", "/api/echo", null, new HttpHeaders(), null))
                    .isInstanceOf(BackendDestinationRejectedException.class)
                    .hasMessage("Backend destination is not approved");
        }
    }

    @Test
    void doesNotFollowRedirectToUnapprovedDestination() throws Exception {
        AtomicInteger redirectedRequests = new AtomicInteger();
        HttpServer destination = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        destination.createContext("/redirected", exchange -> {
            redirectedRequests.incrementAndGet();
            byte[] response = "should-not-be-reached".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) { output.write(response); }
        });
        destination.start();
        HttpServer redirect = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        redirect.createContext("/base/gw/api/echo", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + destination.getAddress().getPort() + "/redirected");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        redirect.start();
        try {
            ResponseEntity<byte[]> response = forward(route("http://127.0.0.1:" + redirect.getAddress().getPort() + "/base/", 1000),
                    "GET", "/api/echo", null, new HttpHeaders(), null);
            assertThat(response.getStatusCode().value()).isEqualTo(302);
            assertThat(response.getHeaders().getFirst(HttpHeaders.LOCATION)).isNull();
            assertThat(redirectedRequests.get()).isZero();
        } finally {
            redirect.stop(0);
            destination.stop(0);
        }
    }

    @Test
    void validatedDnsAnswerIsTheOnlyAddressUsedWhenDnsWouldChange() throws Exception {
        try (Backend backend = new Backend(200, "pinned", 0)) {
            backend.start();
            AtomicInteger resolutions = new AtomicInteger();
            var policy = new BackendDestinationPolicy(
                    new Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties(
                            List.of("backend.example.test:" + backend.server.getAddress().getPort()), true),
                    host -> resolutions.incrementAndGet() == 1
                            ? new InetAddress[]{InetAddress.getByName("127.0.0.1")}
                            : new InetAddress[]{InetAddress.getByName("10.0.0.1")});
            var route = route("http://backend.example.test:" + backend.server.getAddress().getPort() + "/base/", 1000);
            var response = new BackendForwardingService(policy).forward(route, "GET", "/api/echo", null, new HttpHeaders(), null);
            assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("pinned");
            assertThat(resolutions).hasValue(1);
        }
    }

    @Test
    void tlsKeepsCertificateValidationAndHostnameVerificationWithPinnedIp() throws Exception {
        Path directory = Files.createTempDirectory("gatekeeper-tls-test");
        String password = java.util.UUID.randomUUID().toString();
        Path storePath = directory.resolve("test.p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process process = new ProcessBuilder(keytool, "-genkeypair", "-alias", "local", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "2", "-storetype", "PKCS12", "-keystore", storePath.toString(), "-storepass", password,
                "-keypass", password, "-dname", "CN=localhost", "-ext", "SAN=dns:localhost")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor()).isZero();
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (var input = Files.newInputStream(storePath)) { store.load(input, password.toCharArray()); }
            KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keys.init(store, password.toCharArray());
            TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), trust.getTrustManagers(), null);

            HttpsServer backend = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            backend.setHttpsConfigurator(new HttpsConfigurator(context));
            backend.createContext("/", exchange -> {
                byte[] bytes = "tls-ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                try (var output = exchange.getResponseBody()) { output.write(bytes); }
            });
            backend.start();
            try {
                int port = backend.getAddress().getPort();
                DestinationAddressResolver loopback = host -> new InetAddress[]{InetAddress.getByName("127.0.0.1")};
                var mismatchPolicy = new BackendDestinationPolicy(
                        new Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties(List.of("backend.example.test:" + port), true), loopback);
                assertThatThrownBy(() -> new BackendForwardingService(mismatchPolicy, context).forward(
                        route("https://backend.example.test:" + port, 1500), "GET", "/x", null, new HttpHeaders(), null))
                        .isInstanceOf(BackendConnectionException.class);

                var validPolicy = new BackendDestinationPolicy(
                        new Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties(List.of("localhost:" + port), true), loopback);
                var response = new BackendForwardingService(validPolicy, context).forward(
                        route("https://localhost:" + port, 1500), "GET", "/x", null, new HttpHeaders(), null);
                assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("tls-ok");
            } finally { backend.stop(0); }
        } finally {
            Files.deleteIfExists(storePath);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    void filtersSensitiveHopByHopAndConnectionNominatedHeaders() throws Exception {
        try (Backend backend = new Backend(200, "ok", 0)) {
            backend.start();
            HttpHeaders headers = new HttpHeaders();
            headers.add("Authorization", "Bearer internal-or-user-token");
            headers.add("Cookie", "session=private");
            headers.add("X-Api-Key", "private");
            headers.add("Connection", "X-Private");
            headers.add("X-Private", "private");
            headers.add("X-Safe", "keep");
            headers.add("Host", "spoofed.example.test");
            headers.add("Content-Length", "999");
            forward(route(backend.url(), 1000), "GET", "/api/echo", null, headers, null);
            HttpHeaders received = backend.requestHeaders.get();
            assertThat(received.get("X-Safe")).isNotNull();
            for (String forbidden : List.of("Authorization", "Cookie", "X-Api-Key", "X-Private")) {
                assertThat(received.get(forbidden)).as("header %s is filtered", forbidden).isNull();
            }
            assertThat(received.getFirst("Content-Length")).isNotEqualTo("999");
            assertThat(received.getFirst("Host")).contains("127.0.0.1").doesNotContain("spoofed.example.test");
        }
    }

    @Test
    void routesToDifferentConfiguredBackends() throws Exception {
        try (Backend first = new Backend(200, "first", 0); Backend second = new Backend(200, "second", 0)) {
            first.start(); second.start();
            assertThat(new String(forward(route(first.url(), 1000), "GET", "/api/echo", null, new HttpHeaders(), null).getBody(), StandardCharsets.UTF_8)).isEqualTo("first");
            assertThat(new String(forward(route(second.url(), 1000), "GET", "/api/echo", null, new HttpHeaders(), null).getBody(), StandardCharsets.UTF_8)).isEqualTo("second");
        }
    }

    @Test
    void backendConnectionFailureBecomes502() {
        assertThatThrownBy(() -> forward(route("http://127.0.0.1:1", 500), "GET", "/api/echo", null, new HttpHeaders(), null))
                .isInstanceOf(BackendConnectionException.class);
        assertThat(new GatewayExceptionHandler().backendUnavailable().getStatusCode().value()).isEqualTo(502);
    }

    @Test
    void unexpectedGatewayFailureReturnsSanitized500() {
        var response = new GatewayExceptionHandler().unexpectedFailure();
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Gateway request could not be completed");
    }

    @Test
    void backendTimeoutBecomes504() throws Exception {
        try (Backend backend = new Backend(200, "slow", 700)) {
            backend.start();
            assertThatThrownBy(() -> forward(route(backend.url(), 100), "GET", "/api/echo", null, new HttpHeaders(), null))
                    .isInstanceOf(BackendTimeoutException.class);
            assertThat(new GatewayExceptionHandler().backendTimeout().getStatusCode().value()).isEqualTo(504);
        }
    }

    @Test
    void controllerReturns404And405WithAllowedMethods() {
        RouteRegistry registry = new RouteRegistry();
        registry.replaceAll(List.of(route("http://127.0.0.1:1", 1000)));
        GatewayController controller = new GatewayController(new RouteMatcher(registry), forwarding,
                new RouteAuthorizationService(org.mockito.Mockito.mock(ManagementServiceClient.class),
                        new Gatekeeper.Smart_gateway_service.Configuration.ConsumerStatusProperties(0)));
        MockHttpServletRequest notFound = request("GET", "/missing");
        assertThat(controller.forward(notFound, null, null).getStatusCode().value()).isEqualTo(404);
        MockHttpServletRequest notAllowed = request("PATCH", "/api/echo");
        ResponseEntity<?> response = controller.forward(notAllowed, null, null);
        assertThat(response.getStatusCode().value()).isEqualTo(405);
        assertThat(response.getHeaders().getFirst(HttpHeaders.ALLOW)).isEqualTo("DELETE, GET, POST, PUT");
    }

    @Test
    void concurrentRequestsCanUseDifferentTargets() throws Exception {
        try (Backend first = new Backend(200, "one", 0); Backend second = new Backend(200, "two", 0)) {
            first.start(); second.start();
            AtomicInteger successes = new AtomicInteger();
            var pool = Executors.newFixedThreadPool(8);
            try {
                var tasks = java.util.stream.IntStream.range(0, 20).<java.util.concurrent.Callable<Void>>mapToObj(i -> () -> {
                    String expected = i % 2 == 0 ? "one" : "two";
                    String target = i % 2 == 0 ? first.url() : second.url();
                    String actual = new String(forward(route(target, 1000), "GET", "/api/echo", null, new HttpHeaders(), null).getBody(), StandardCharsets.UTF_8);
                    if (!expected.equals(actual)) throw new AssertionError("Wrong backend response");
                    successes.incrementAndGet();
                    return null;
                }).toList();
                for (var result : pool.invokeAll(tasks)) result.get();
            } finally { pool.shutdownNow(); }
            assertThat(successes.get()).isEqualTo(20);
        }
    }

    private static ResponseEntity<byte[]> forward(ApiRouteConfiguration route, String method, String path, String query,
                                                  HttpHeaders headers, byte[] body) {
        return new BackendForwardingService(policyFor(route.targetBaseUrl())).forward(route, method, path, query, headers, body);
    }

    private static BackendDestinationPolicy policyFor(String baseUrl) {
        java.net.URI uri = java.net.URI.create(baseUrl);
        int port = uri.getPort() < 0 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
        return new BackendDestinationPolicy(new Gatekeeper.Smart_gateway_service.Configuration.BackendDestinationProperties(
                List.of(uri.getHost() + ":" + port), true), java.net.InetAddress::getAllByName);
    }

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        request.setRequestURI(path);
        request.setServletPath(path);
        return request;
    }

    private static ApiRouteConfiguration route(String baseUrl, int timeout, HeaderRuleConfiguration... rules) {
        return route(baseUrl, timeout, List.of(rules));
    }

    private static ApiRouteConfiguration route(String baseUrl, int timeout, List<HeaderRuleConfiguration> rules) {
        return new ApiRouteConfiguration(1L, 42L, "echo", "Echo", "/api/echo", baseUrl, "/gw/",
                100, timeout, false, true, 1, List.of("GET", "POST", "PUT", "DELETE"), rules,
                LocalDateTime.now(), LocalDateTime.now());
    }

    private static final class Backend implements AutoCloseable {
        private final int status;
        private final String responseBody;
        private final long delayMs;
        private final ConcurrentLinkedQueue<String> requests = new ConcurrentLinkedQueue<>();
        private final AtomicReference<HttpHeaders> requestHeaders = new AtomicReference<>();
        private HttpServer server;
        private ExecutorService executor;
        Backend(int status, String responseBody, long delayMs) { this.status = status; this.responseBody = responseBody; this.delayMs = delayMs; }
        void start() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            executor = Executors.newCachedThreadPool();
            server.setExecutor(executor);
            server.createContext("/", this::handle);
            server.start();
        }
        String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/base/"; }
        private void handle(HttpExchange exchange) throws IOException {
            try {
                if (delayMs > 0) Thread.sleep(delayMs);
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + (body.isEmpty() ? "" : " " + body));
            HttpHeaders headers = new HttpHeaders();
            exchange.getRequestHeaders().forEach(headers::put);
            requestHeaders.set(headers);
            exchange.getResponseHeaders().add("X-Backend", "mock");
            exchange.getResponseHeaders().add("Set-Cookie", "backend-secret=value");
            exchange.getResponseHeaders().add("Connection", "X-Internal");
            exchange.getResponseHeaders().add("X-Internal", "not-forwarded");
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            if (status == 204 || status == 304) exchange.sendResponseHeaders(status, -1);
            else { exchange.sendResponseHeaders(status, bytes.length); exchange.getResponseBody().write(bytes); }
            exchange.close();
        }
        @Override public void close() { if (server != null) server.stop(0); if (executor != null) executor.shutdownNow(); }
    }
}
