package io.github.erselseyit.basestation.station.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import io.github.erselseyit.basestation.common.security.ServiceCallSigner;

@DisplayName("Questions to the monitoring service")
class MonitoringServiceClientCallTest {

    private MockRestServiceServer monitoringService;
    private MonitoringServiceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        monitoringService = MockRestServiceServer.bindTo(builder).build();
        client = new MonitoringServiceClient(builder, "http://monitoring",
                new ServiceCallSigner("base-station-service", "secret"));
    }

    @Test
    @DisplayName("Are signed for one station")
    void latestOfOneStation() {
        expectSignedCall("/api/v1/metrics/station/1/latest", "{\"value\": 60.0}");

        assertThat(client.getLatestMetricsSync(1L)).containsEntry("value", 60.0);
        monitoringService.verify();
    }

    @Test
    @DisplayName("Are signed for several stations")
    void latestOfSeveralStations() {
        expectSignedCall("/api/v1/metrics/batch/latest", "{\"1\": {\"value\": 60.0}}");

        assertThat(client.getLatestMetricsBatch(List.of(1L))).containsEntry(1L, Map.of("value", 60.0));
        monitoringService.verify();
    }

    private void expectSignedCall(String path, String answer) {
        monitoringService.expect(requestTo("http://monitoring" + path))
                .andExpect(header("X-User-Role", "SERVICE"))
                .andExpect(header("X-Internal-Auth", containsString(".base-station-service:SERVICE:")))
                .andRespond(withSuccess(answer, MediaType.APPLICATION_JSON));
    }
}
