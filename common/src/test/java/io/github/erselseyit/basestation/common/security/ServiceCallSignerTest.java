package io.github.erselseyit.basestation.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("Calls from one service to another")
class ServiceCallSignerTest {

    private static final String SECRET = "test-secret-key-for-hmac-verification";

    @Test
    @DisplayName("Are accepted by a service that knows the same secret")
    void signedCall_IsAccepted() throws Exception {
        assertThat(statusAtTheOtherService(headersOf(new ServiceCallSigner("monitoring-service", SECRET)))).isEqualTo(200);
    }

    @Test
    @DisplayName("Are refused when the secret is another one")
    void callSignedWithAnotherSecret_IsRefused() throws Exception {
        assertThat(statusAtTheOtherService(headersOf(new ServiceCallSigner("monitoring-service", "another secret")))).isEqualTo(403);
    }

    @Test
    @DisplayName("Say which service calls")
    void call_NamesTheService() throws Exception {
        HttpHeaders headers = headersOf(new ServiceCallSigner("monitoring-service", SECRET));

        assertThat(headers.getFirst("X-User-Name")).isEqualTo("monitoring-service");
        assertThat(headers.getFirst("X-User-Role")).isEqualTo("SERVICE");
    }

    @Test
    @DisplayName("Carry no signature when no secret is set")
    void withoutSecret_ThereIsNoSignature() throws Exception {
        HttpHeaders headers = headersOf(new ServiceCallSigner("monitoring-service", ""));

        assertThat(headers.getFirst("X-Internal-Auth")).isNull();
        assertThat(headers.getFirst("X-User-Name")).isEqualTo("monitoring-service");
    }

    private static HttpHeaders headersOf(ServiceCallSigner signer) throws Exception {
        MockClientHttpRequest call = new MockClientHttpRequest(HttpMethod.GET, URI.create("http://station/api/v1/stations"));
        signer.intercept(call, new byte[0], (request, body) -> new MockClientHttpResponse());
        return call.getHeaders();
    }

    private static int statusAtTheOtherService(HttpHeaders headers) throws Exception {
        InternalAuthFilter filter = new InternalAuthFilter();
        ReflectionTestUtils.setField(filter, "internalSecret", SECRET);
        ReflectionTestUtils.setField(filter, "authEnabled", true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/stations");
        headers.forEach((name, values) -> values.forEach(value -> request.addHeader(name, value)));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilterInternal(request, response, new MockFilterChain());
        return response.getStatus();
    }
}
