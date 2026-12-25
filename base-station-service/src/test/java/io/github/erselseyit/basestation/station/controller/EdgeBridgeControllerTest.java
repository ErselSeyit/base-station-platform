package io.github.erselseyit.basestation.station.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import io.github.erselseyit.basestation.station.config.TestConfig;
import io.github.erselseyit.basestation.station.config.TestSecurityConfig;
import io.github.erselseyit.basestation.station.service.EdgeBridgeService;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK, classes = { EdgeBridgeController.class, TestConfig.class, TestSecurityConfig.class })
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.cache.type=none")
@DisplayName("Bridge registration")
class EdgeBridgeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EdgeBridgeService service;

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"bridgeId\": null}", "{\"bridgeId\": \" \"}" })
    @DisplayName("Is refused without an id")
    void register_WithoutId_Returns400(String body) throws Exception {
        register(body).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Needs nothing but an id")
    void register_WithId_Returns200() throws Exception {
        register("{\"bridgeId\": \"bridge-1\"}").andExpect(status().isOk());
        verify(service).register(any());
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/edge-bridges/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
