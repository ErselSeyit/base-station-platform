package io.github.erselseyit.basestation.station.service;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import io.github.erselseyit.basestation.common.security.ServiceCallSigner;
import io.github.erselseyit.basestation.station.repository.DeviceCommandRepository;

@DisplayName("Result of a command")
class DeviceCommandCallTest {

    @Test
    @DisplayName("Reaches the monitoring service as a signed call")
    void result_IsSentAsASignedCall() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer monitoringService = MockRestServiceServer.bindTo(builder).build();
        monitoringService.expect(requestTo("http://monitoring/api/v1/son/rec-1/execute/result"))
                .andExpect(header("X-User-Role", "SERVICE"))
                .andExpect(header("X-Internal-Auth", containsString(".base-station-service:SERVICE:")))
                .andRespond(withSuccess());

        DeviceCommandService service = new DeviceCommandService(mock(DeviceCommandRepository.class), builder,
                new ServiceCallSigner("base-station-service", "secret"));
        ReflectionTestUtils.setField(service, "monitoringServiceUrl", "http://monitoring");
        service.notifySONResult("rec-1", true, "ok");

        monitoringService.verify();
    }
}
