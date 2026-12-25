package io.github.erselseyit.basestation.station.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import io.github.erselseyit.basestation.station.config.TestConfig;
import io.github.erselseyit.basestation.station.config.TestSecurityConfig;
import io.github.erselseyit.basestation.station.dto.BulkImportRequest;
import io.github.erselseyit.basestation.station.dto.BulkImportRequest.ImportOptions;
import io.github.erselseyit.basestation.station.service.BulkProvisioningService;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK, classes = { BulkProvisioningController.class, TestConfig.class, TestSecurityConfig.class })
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.cache.type=none")
@DisplayName("Bulk import requests")
class BulkProvisioningControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BulkProvisioningService bulkService;

    private ImportOptions optionsReadFrom(String optionsJson) throws Exception {
        String station = """
                {"stationName": "BS-1", "location": "Brussels", "latitude": 50.85, "longitude": 4.35, "stationType": "MACRO_CELL"}""";

        mockMvc.perform(post("/api/v1/stations/bulk/import")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"stations\": [" + station + "]" + optionsJson + "}"))
                .andExpect(status().isOk());

        ArgumentCaptor<BulkImportRequest> request = ArgumentCaptor.forClass(BulkImportRequest.class);
        verify(bulkService).importStations(request.capture());
        return request.getValue().options();
    }

    @Test
    @DisplayName("Uses the defaults when there are no options")
    void noOptions() throws Exception {
        assertThat(optionsReadFrom("")).isEqualTo(new ImportOptions());
    }

    @Test
    @DisplayName("Reads an option that was left out as false")
    void someOptionsLeftOut() throws Exception {
        assertThat(optionsReadFrom(", \"options\": {\"dryRun\": true}"))
                .isEqualTo(new ImportOptions(false, false, false, true));
    }

    @Test
    @DisplayName("Reads an option that is null as false")
    void optionIsNull() throws Exception {
        assertThat(optionsReadFrom(", \"options\": {\"skipDuplicates\": null, \"dryRun\": true}"))
                .isEqualTo(new ImportOptions(false, false, false, true));
    }
}
