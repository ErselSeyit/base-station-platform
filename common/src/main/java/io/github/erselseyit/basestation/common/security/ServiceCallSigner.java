package io.github.erselseyit.basestation.common.security;

import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_INTERNAL_AUTH;
import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_NAME;
import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_ROLE;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;

/**
 * Signs the calls that one service makes to another.
 *
 * <p>Every service refuses a call without the signature that {@link InternalAuthFilter} checks.
 * The gateway signs the calls it passes on. A call that starts inside a service needs the same.
 *
 * <p>Add it only to clients that talk to our own services: the signature must not leave the platform.
 */
@Component
public class ServiceCallSigner implements ClientHttpRequestInterceptor {

    private final String serviceName;
    private final String secret;

    public ServiceCallSigner(
            @Value("${spring.application.name:unknown-service}") String serviceName,
            @Value("${security.internal.secret:}") String secret) {
        this.serviceName = serviceName;
        this.secret = secret;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        HttpHeaders headers = request.getHeaders();
        headers.set(HEADER_USER_NAME, serviceName);
        headers.set(HEADER_USER_ROLE, Roles.SERVICE);
        if (!secret.isBlank()) {
            headers.set(HEADER_INTERNAL_AUTH, signature());
        }
        return execution.execute(request, body);
    }

    private String signature() {
        String payload = String.join(":", serviceName, Roles.SERVICE, String.valueOf(System.currentTimeMillis()));
        return InternalAuthFilter.computeHmac(payload, secret) + "." + payload;
    }
}
