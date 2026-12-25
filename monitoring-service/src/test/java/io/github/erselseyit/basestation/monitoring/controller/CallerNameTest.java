package io.github.erselseyit.basestation.monitoring.controller;

import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_NAME;
import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_ROLE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.github.erselseyit.basestation.monitoring.config.SecurityConfig;
import io.github.erselseyit.basestation.monitoring.service.DiagnosticSessionService;
import io.github.erselseyit.basestation.monitoring.service.SONService;
import io.github.erselseyit.basestation.monitoring.service.ThresholdConfigService;

/**
 * Changes are stored with the name of the person who made them.
 *
 * <p>Runs with the real security settings, because they decide where a controller finds that name.
 */
@WebMvcTest({ ThresholdConfigController.class, SONController.class, DiagnosticController.class })
@Import(SecurityConfig.class)
@ActiveProfiles("test")
@DisplayName("Name of the caller")
class CallerNameTest {

    private static final String CALLER = "operator-7";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ThresholdConfigService thresholds;

    @MockitoBean
    private SONService recommendations;

    @MockitoBean
    private DiagnosticSessionService sessions;

    @Test
    @DisplayName("New limits")
    void createLimits() throws Exception {
        send("ADMIN", post("/api/v1/thresholds"), "{\"configType\": \"cpu\"}");
        verify(thresholds).saveConfig(any(), eq(CALLER));
    }

    @Test
    @DisplayName("Changed limits")
    void changeLimits() throws Exception {
        send("OPERATOR", put("/api/v1/thresholds/cpu"), "{}");
        verify(thresholds).saveConfig(any(), eq(CALLER));
    }

    @Test
    @DisplayName("Single changed values")
    void changeSingleValues() throws Exception {
        send("OPERATOR", put("/api/v1/thresholds/cpu/thresholds"), "{\"warning\": 80.0}");
        verify(thresholds).updateThresholds("cpu", Map.of("warning", 80.0), CALLER);
    }

    @Test
    @DisplayName("Approved recommendation")
    void approve() throws Exception {
        send("OPERATOR", post("/api/v1/son/rec-1/approve"), "");
        verify(recommendations).approve("rec-1", CALLER);
    }

    @Test
    @DisplayName("Rejected recommendation")
    void reject() throws Exception {
        send("OPERATOR", post("/api/v1/son/rec-1/reject"), "{\"reason\": \"too risky\"}");
        verify(recommendations).reject("rec-1", CALLER, "too risky");
    }

    @Test
    @DisplayName("Rolled back recommendation")
    void rollBack() throws Exception {
        send("OPERATOR", post("/api/v1/son/rec-1/rollback"), "{\"reason\": \"no effect\"}");
        verify(recommendations).rollback("rec-1", CALLER, "no effect");
    }

    @Test
    @DisplayName("Feedback on a diagnosis")
    void feedback() throws Exception {
        send("OPERATOR", post("/api/v1/diagnostics/s-1/feedback"), "{\"wasEffective\": true}");
        verify(sessions).submitFeedback("s-1", true, null, null, null, CALLER);
    }

    private void send(String role, MockHttpServletRequestBuilder request, String body) throws Exception {
        mockMvc.perform(request
                .header(HEADER_USER_NAME, CALLER)
                .header(HEADER_USER_ROLE, role)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
