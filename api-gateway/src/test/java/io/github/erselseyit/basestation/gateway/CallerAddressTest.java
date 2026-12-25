package io.github.erselseyit.basestation.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import com.sun.net.httpserver.HttpServer;

/**
 * Sends real requests through the gateway to a small server that stands in for
 * auth-service. The services write the caller's address to the security log, so
 * it has to survive the gateway.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "jwt.secret=only-for-this-test-0123456789-0123456789",
        // No Redis here: the rate limiter lets requests pass when it is away
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
@DisplayName("Caller address behind the gateway")
class CallerAddressTest {

    private static final String LOGIN = "/api/v1/auth/login";
    private static final String CALLER = "203.0.113.7";
    private static final AtomicReference<List<String>> FORWARDED_FOR = new AtomicReference<>();
    private static HttpServer authService;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void routeToStandIn(DynamicPropertyRegistry registry) throws IOException {
        if (authService == null) {
            authService = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            authService.createContext(LOGIN, exchange -> {
                FORWARDED_FOR.set(exchange.getRequestHeaders().get("X-Forwarded-For"));
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            authService.start();
        }
        registry.add("ROUTE_AUTH_URL", () -> "http://127.0.0.1:" + authService.getAddress().getPort());
    }

    @AfterAll
    static void stopStandIn() {
        authService.stop(0);
        authService = null;
    }

    private void login(String forwardedFor) {
        FORWARDED_FOR.set(null);
        WebTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build()
                .post().uri(LOGIN)
                .header("X-Forwarded-For", forwardedFor)
                .exchange()
                .expectStatus().isNoContent();
    }

    /** The services take the first address of the header, see RequestUtils.getClientIp. */
    private static String addressTheServicesSee() {
        assertThat(FORWARDED_FOR.get()).isNotEmpty();
        return FORWARDED_FOR.get().getFirst().split(",")[0].trim();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { CALLER, CALLER + ", 10.0.0.5", CALLER + ", 10.0.0.5, 172.18.0.4" })
    @DisplayName("Keeps the caller's address behind one or more proxies")
    void keepsTheCallerAddress(String forwardedFor) {
        login(forwardedFor);

        assertThat(addressTheServicesSee()).isEqualTo(CALLER);
    }

    @Nested
    @TestPropertySource(properties = "GATEWAY_TRUSTED_PROXIES=10[.].*")
    @DisplayName("When the request does not come from a trusted proxy")
    class UnknownProxy {

        @Test
        @DisplayName("Drops the address, because anybody could have made it up")
        void dropsTheCallerAddress() {
            login(CALLER);

            assertThat(FORWARDED_FOR.get()).satisfiesAnyOf(
                    values -> assertThat(values).isNull(),
                    values -> assertThat(values).noneMatch(value -> value.contains(CALLER)));
        }
    }
}
