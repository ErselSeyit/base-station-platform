package io.github.erselseyit.basestation.monitoring.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.OptimisticLockingFailureException;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.erselseyit.basestation.monitoring.model.ThresholdConfig;
import io.github.erselseyit.basestation.monitoring.repository.ThresholdConfigRepository;
import io.github.erselseyit.basestation.monitoring.support.MongoTestDatabase;

/** Runs against a real MongoDB, because the database decides whether a save adds or replaces. */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Limits")
class ThresholdConfigServiceTest {

    private ThresholdConfigRepository repository;
    private ThresholdConfigService service;

    @BeforeEach
    void connect() {
        repository = MongoTestDatabase.repository(MongoTestDatabase.empty("limits"), ThresholdConfigRepository.class);
        service = new ThresholdConfigService(repository, mock(RabbitTemplate.class));
    }

    @Test
    @DisplayName("Saving the same type again replaces it")
    void saveTwice_KeepsOne() {
        service.saveConfig(limits(70.0), "first");
        service.saveConfig(limits(65.0), "second");

        assertThat(repository.findAll()).singleElement().satisfies(saved -> {
            assertThat(saved.getThresholds()).containsEntry("warning", 65.0);
            assertThat(saved.getUpdatedBy()).isEqualTo("second");
        });
    }

    @Test
    @DisplayName("Single values can be changed after a second save")
    void changeSingleValue_AfterASecondSave() {
        service.saveConfig(limits(70.0), "first");
        service.saveConfig(limits(65.0), "second");

        assertThat(service.updateThresholds("cpu", Map.of("critical", 95.0), "third")).get()
                .extracting(ThresholdConfig::getThresholds).isEqualTo(Map.of("warning", 65.0, "critical", 95.0));
    }

    @Test
    @DisplayName("A save that is based on an old version is refused")
    void saveOfAnOldVersion_IsRefused() {
        Long old = service.saveConfig(limits(70.0), "first").getVersion();
        service.saveConfig(limits(65.0), "second");

        ThresholdConfig late = limits(60.0);
        late.setVersion(old);
        assertThatThrownBy(() -> service.saveConfig(late, "third")).isInstanceOf(OptimisticLockingFailureException.class);
    }

    private static ThresholdConfig limits(double warning) {
        ThresholdConfig config = new ThresholdConfig("cpu", "CPU");
        config.getThresholds().put("warning", warning);
        return config;
    }
}
