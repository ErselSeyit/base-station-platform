package io.github.erselseyit.basestation.station.controller;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import io.github.erselseyit.basestation.station.config.TestConfig;
import io.github.erselseyit.basestation.station.config.TestSecurityConfig;
import io.github.erselseyit.basestation.station.dto.BaseStationDTO;
import io.github.erselseyit.basestation.station.model.StationStatus;
import io.github.erselseyit.basestation.station.model.StationType;
import io.github.erselseyit.basestation.station.service.BaseStationService;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK, classes = { BaseStationController.class, TestConfig.class, TestSecurityConfig.class })
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.data.jpa.repositories.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.datasource.url=jdbc:h2:mem:testdb",
        "spring.cache.type=none"
})
class BaseStationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BaseStationService service;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createStation_returnsCreatedStation() throws Exception {
        // Verify dependencies are not null
        assertNotNull(objectMapper, "ObjectMapper should be autowired and not null");
        assertNotNull(MediaType.APPLICATION_JSON, "MediaType.APPLICATION_JSON constant should not be null");

        BaseStationDTO dto = createTestDTO();
        assertNotNull(dto, "Test DTO should not be null");

        BaseStationDTO created = createTestDTOWithId(1L);
        assertNotNull(created, "Created DTO should not be null");

        // Use any() matcher to match any BaseStationDTO instance (type-safe)
        // The created DTO is verified as non-null above
        when(service.createStation(any(BaseStationDTO.class)))
                .thenReturn(created);

        String jsonContent = serializeToJson(dto);
        assertNotNull(jsonContent, "JSON content should not be null after serialization");

        MediaType contentType = getApplicationJsonMediaType();
        assertNotNull(contentType, "Content type should not be null");

        mockMvc.perform(post("/api/v1/stations")
                .contentType(contentType)
                .content(jsonContent))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.stationName").value("BS-001"));
    }

    @Test
    void updateStationStatus_returnsTheChangedStation() throws Exception {
        when(service.updateStationStatus(1L, StationStatus.OFFLINE)).thenReturn(createTestDTOWithId(1L));

        mockMvc.perform(patch("/api/v1/stations/1/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"OFFLINE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L));
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"status\": null}", "{\"status\": \"SLEEPY\"}" })
    void updateStationStatus_returns400WithoutAKnownStatus(String body) throws Exception {
        mockMvc.perform(patch("/api/v1/stations/1/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getStationById_returnsStationWhenFound() throws Exception {
        BaseStationDTO dto = createTestDTOWithId(1L);

        when(service.getStationById(1L)).thenReturn(Optional.of(dto));

        mockMvc.perform(get("/api/v1/stations/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.stationName").value("BS-001"));
    }

    @Test
    void getStationById_returns404WhenNotFound() throws Exception {
        when(service.getStationById(1L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/stations/1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getAllStations_returnsAllStations() throws Exception {
        BaseStationDTO dto1 = createTestDTOWithId(1L);
        BaseStationDTO dto2 = BaseStationDTO.builder()
                .id(2L)
                .stationName("BS-002")
                .location("Downtown")
                .latitude(40.7128)
                .longitude(-74.0060)
                .stationType(StationType.MACRO_CELL)
                .status(StationStatus.ACTIVE)
                .build();

        when(service.getAllStations()).thenReturn(List.of(dto1, dto2));

        mockMvc.perform(get("/api/v1/stations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void updateStation_returnsUpdatedStation() throws Exception {
        // Verify dependencies are not null
        assertNotNull(objectMapper, "ObjectMapper should be autowired and not null");
        assertNotNull(MediaType.APPLICATION_JSON, "MediaType.APPLICATION_JSON constant should not be null");

        BaseStationDTO dto = BaseStationDTO.builder()
                .id(1L)
                .stationName("BS-001-Updated")
                .location("Downtown")
                .latitude(40.7128)
                .longitude(-74.0060)
                .stationType(StationType.MACRO_CELL)
                .status(StationStatus.ACTIVE)
                .build();
        assertNotNull(dto, "Test DTO should not be null");

        // Use any() matcher to match any BaseStationDTO instance (type-safe)
        when(service.updateStation(eq(1L), any(BaseStationDTO.class)))
                .thenReturn(dto);

        // Verify the mock return value is not null
        assertNotNull(dto, "Mock service should return a non-null updated DTO");

        String jsonContent = serializeToJson(dto);
        assertNotNull(jsonContent, "JSON content should not be null after serialization");

        MediaType contentType = getApplicationJsonMediaType();
        assertNotNull(contentType, "Content type should not be null");

        mockMvc.perform(put("/api/v1/stations/1")
                .contentType(contentType)
                .content(jsonContent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationName").value("BS-001-Updated"));
    }

    @Test
    void deleteStation_returns204() throws Exception {
        mockMvc.perform(delete("/api/v1/stations/1"))
                .andExpect(status().isNoContent());
    }

    private BaseStationDTO createTestDTO() {
        return BaseStationDTO.builder()
                .stationName("BS-001")
                .location("Downtown")
                .latitude(40.7128)
                .longitude(-74.0060)
                .stationType(StationType.MACRO_CELL)
                .status(StationStatus.ACTIVE)
                .build();
    }

    private BaseStationDTO createTestDTOWithId(Long id) {
        return BaseStationDTO.builder()
                .id(id)
                .stationName("BS-001")
                .location("Downtown")
                .latitude(40.7128)
                .longitude(-74.0060)
                .stationType(StationType.MACRO_CELL)
                .status(StationStatus.ACTIVE)
                .build();
    }

    /**
     * Safely serializes an object to JSON string with null checks and exception handling.
     *
     * @param object the object to serialize
     * @return JSON string representation
     * @throws IllegalStateException if objectMapper is null or serialization fails
     */
    private String serializeToJson(Object object) {
        if (objectMapper == null) {
            throw new IllegalStateException("ObjectMapper is null - cannot serialize object to JSON");
        }
        try {
            String json = objectMapper.writeValueAsString(object);
            if (json == null) {
                throw new IllegalStateException("ObjectMapper.writeValueAsString returned null");
            }
            return json;
        } catch (JacksonException e) {
            throw new IllegalStateException("Failed to serialize object to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Safely retrieves APPLICATION_JSON MediaType with null check.
     *
     * @return MediaType.APPLICATION_JSON
     * @throws IllegalStateException if MediaType.APPLICATION_JSON is null
     */
    private MediaType getApplicationJsonMediaType() {
        MediaType mediaType = MediaType.APPLICATION_JSON;
        if (mediaType == null) {
            throw new IllegalStateException("MediaType.APPLICATION_JSON constant is null");
        }
        return mediaType;
    }

}
