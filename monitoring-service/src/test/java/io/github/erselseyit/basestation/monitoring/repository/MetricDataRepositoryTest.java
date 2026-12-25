package io.github.erselseyit.basestation.monitoring.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.erselseyit.basestation.monitoring.model.MetricData;
import io.github.erselseyit.basestation.monitoring.model.MetricType;
import io.github.erselseyit.basestation.monitoring.support.MongoTestDatabase;

/** Runs against a real MongoDB, because only the database can tell whether a query is right. */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Measurements in the database")
class MetricDataRepositoryTest {

    private static final LocalDateTime NOON = LocalDateTime.of(2026, 1, 31, 12, 0);

    private MetricDataRepository repository;

    @BeforeEach
    void connect() {
        repository = MongoTestDatabase.repository(MongoTestDatabase.empty("measurements"), MetricDataRepository.class);
    }

    @Test
    @DisplayName("The newest one of a station is found among several")
    void latest_AmongSeveral_IsTheNewest() {
        save(1L, 40.0, NOON.minusMinutes(10));
        save(1L, 60.0, NOON);
        save(1L, 50.0, NOON.minusMinutes(5));
        save(2L, 99.0, NOON.plusMinutes(1));

        assertThat(repository.findTopByStationIdOrderByTimestampDesc(1L))
                .get().extracting(MetricData::getValue).isEqualTo(60.0);
    }

    @Test
    @DisplayName("A station without measurements has no newest one")
    void latest_WithoutMeasurements_IsEmpty() {
        assertThat(repository.findTopByStationIdOrderByTimestampDesc(1L)).isEmpty();
    }

    private void save(Long stationId, Double value, LocalDateTime timestamp) {
        MetricData metric = new MetricData(stationId, "BS-" + stationId, MetricType.CPU_USAGE, value, "%");
        metric.setTimestamp(timestamp);
        repository.save(metric);
    }
}
