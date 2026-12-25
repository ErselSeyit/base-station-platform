package io.github.erselseyit.basestation.monitoring.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.erselseyit.basestation.monitoring.config.TestSecurityConfig;
import io.github.erselseyit.basestation.monitoring.service.ThresholdConfigService;

@WebMvcTest(ThresholdConfigController.class)
@Import(TestSecurityConfig.class)
@ActiveProfiles("test")
@DisplayName("Requests about limits")
class ThresholdConfigControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ThresholdConfigService service;

    @Test
    @DisplayName("A change that is based on an old version gets a 409")
    void updateOfAnOldVersion_Returns409() throws Exception {
        when(service.saveConfig(any(), any())).thenThrow(new OptimisticLockingFailureException("version 1"));

        mockMvc.perform(put("/api/v1/thresholds/cpu").with(user("operator-7"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": 1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details").value("Someone else changed this in the meantime. Load it again and repeat your change."));
    }
}
