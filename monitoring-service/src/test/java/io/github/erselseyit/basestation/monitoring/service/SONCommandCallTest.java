package io.github.erselseyit.basestation.monitoring.service;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import io.github.erselseyit.basestation.common.security.ServiceCallSigner;
import io.github.erselseyit.basestation.monitoring.model.SONRecommendation;
import io.github.erselseyit.basestation.monitoring.model.SONRecommendation.SONFunction;
import io.github.erselseyit.basestation.monitoring.repository.SONRecommendationRepository;

@DisplayName("Approved recommendation")
class SONCommandCallTest {

    @Test
    @DisplayName("Reaches the station service as a signed call")
    void approve_SendsASignedCommand() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer stationService = MockRestServiceServer.bindTo(builder).build();
        stationService.expect(requestTo("http://station/api/v1/stations/1/commands/son"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-User-Role", "SERVICE"))
                .andExpect(header("X-Internal-Auth", containsString(".monitoring-service:SERVICE:")))
                .andExpect(jsonPath("$.sonRecommendationId").value("rec-1"))
                .andRespond(withStatus(HttpStatus.CREATED));

        SONRecommendation recommendation = new SONRecommendation(1L, SONFunction.MLB, "adjust_capacity");
        recommendation.setId("rec-1");
        SONRecommendationRepository repository = mock(SONRecommendationRepository.class);
        when(repository.findById("rec-1")).thenReturn(Optional.of(recommendation));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));

        SONService service = new SONService(repository, builder, new ServiceCallSigner("monitoring-service", "secret"));
        ReflectionTestUtils.setField(service, "baseStationServiceUrl", "http://station");
        service.approve("rec-1", "operator-7");

        stationService.verify();
    }
}
