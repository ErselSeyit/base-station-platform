package io.github.erselseyit.basestation.monitoring.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.erselseyit.basestation.monitoring.dto.MetricDataDTO;
import io.github.erselseyit.basestation.monitoring.model.MetricData;
import io.github.erselseyit.basestation.monitoring.model.MetricType;
import io.github.erselseyit.basestation.monitoring.model.ThresholdConfig;
import io.github.erselseyit.basestation.monitoring.repository.MetricDataRepository;
import io.github.erselseyit.basestation.monitoring.repository.ThresholdConfigRepository;
import io.github.erselseyit.basestation.monitoring.service.MonitoringService;
import io.github.erselseyit.basestation.monitoring.service.ThresholdConfigService;

/** Runs against a real Redis, because a value can come back from it as another type. */
@Testcontainers(disabledWithoutDocker = true)
@SpringJUnitConfig
@DisplayName("Answers with the cache switched on")
class CachedAnswersTest {

    private static final LocalDateTime MORNING = LocalDateTime.of(2026, 1, 31, 8, 0);
    private static final LocalDateTime EVENING = LocalDateTime.of(2026, 1, 31, 20, 0);

    @Container
    @SuppressWarnings("resource") // closed by Testcontainers
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Configuration
    @Import({ RedisConfig.class, ThresholdConfigService.class, MonitoringService.class })
    static class Setup {
        @Bean
        LettuceConnectionFactory redis() {
            return new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        }
    }

    @MockitoBean
    private ThresholdConfigRepository limits;

    @MockitoBean
    private MetricDataRepository measurements;

    @MockitoBean
    private RabbitTemplate messages;

    @MockitoBean
    private MongoTemplate database;

    @Autowired
    private ThresholdConfigService limitService;

    @Autowired
    private MonitoringService monitoringService;

    @Test
    @DisplayName("A limit can be read twice")
    void limit_ReadTwice() {
        when(limits.findByConfigType("cpu")).thenReturn(Optional.of(new ThresholdConfig("cpu", "CPU")));

        limitService.getConfig("cpu");

        assertThat(limitService.getConfig("cpu").map(ThresholdConfig::getConfigType)).contains("cpu");
    }

    @Test
    @DisplayName("An unknown limit is simply not there")
    void unknownLimit_IsEmpty() {
        when(limits.findByConfigType("none")).thenReturn(Optional.empty());

        assertThat(limitService.getConfig("none")).isEmpty();
    }

    @Test
    @DisplayName("Two time ranges on one day get their own measurements")
    void twoRangesOnOneDay() {
        when(measurements.findByTimestampBetween(eq(MORNING), any(), any())).thenReturn(List.of(measured(40.0)));
        when(measurements.findByTimestampBetween(eq(EVENING), any(), any())).thenReturn(List.of(measured(60.0)));

        assertThat(oneHourFrom(MORNING)).extracting(MetricDataDTO::getValue).containsExactly(40.0);
        assertThat(oneHourFrom(EVENING)).extracting(MetricDataDTO::getValue).containsExactly(60.0);
    }

    private List<MetricDataDTO> oneHourFrom(LocalDateTime start) {
        return monitoringService.getMetricsByTimeRangeWithLimit(start, start.plusHours(1), 10, false);
    }

    private static MetricData measured(double value) {
        return new MetricData(1L, "BS-1", MetricType.CPU_USAGE, value, "%");
    }
}
