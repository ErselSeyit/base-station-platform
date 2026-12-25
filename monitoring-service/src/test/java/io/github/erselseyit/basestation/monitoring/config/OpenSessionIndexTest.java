package io.github.erselseyit.basestation.monitoring.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.erselseyit.basestation.common.dto.AlertEvent;
import io.github.erselseyit.basestation.monitoring.model.DiagnosticSession;
import io.github.erselseyit.basestation.monitoring.model.DiagnosticStatus;
import io.github.erselseyit.basestation.monitoring.repository.DiagnosticSessionRepository;
import io.github.erselseyit.basestation.monitoring.service.DiagnosticProblemCodeMapper;
import io.github.erselseyit.basestation.monitoring.service.DiagnosticSessionService;
import io.github.erselseyit.basestation.monitoring.service.LearningPatternService;
import io.github.erselseyit.basestation.monitoring.support.MongoTestDatabase;

/** One fault often raises several alarms. The tower must still get its repair only once. */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("One open problem per station and kind")
class OpenSessionIndexTest {

    private static final int ALARMS = 8;

    private DiagnosticSessionRepository sessions;
    private DiagnosticSessionService service;
    private OpenSessionIndex index;

    @BeforeEach
    void connect() {
        MongoTemplate database = MongoTestDatabase.empty("sessions");
        sessions = MongoTestDatabase.repository(database, DiagnosticSessionRepository.class);
        service = new DiagnosticSessionService(sessions, mock(LearningPatternService.class),
                mock(RabbitTemplate.class), new DiagnosticProblemCodeMapper());
        index = new OpenSessionIndex(database);
    }

    @Test
    @DisplayName("Alarms at the same moment open the problem once and all get to see it")
    void simultaneousAlarms_ShareOneSession() {
        index.create();

        List<String> problems = atTheSameMoment(alarm ->
                service.createSession(alert(alarm % 2 == 0 ? "CPU_USAGE" : "TEMPERATURE"), "PRB-" + alarm).getProblemId());

        assertThat(sessions.findAll()).singleElement()
                .satisfies(open -> assertThat(problems).hasSize(ALARMS).containsOnly(open.getProblemId()));
    }

    @Test
    @DisplayName("A problem that was closed can come back")
    void closedProblem_CanComeBack() {
        index.create();
        DiagnosticSession first = service.createSession(alert("CPU_USAGE"), "PRB-1");
        first.setStatus(DiagnosticStatus.RESOLVED);
        sessions.save(first);

        service.createSession(alert("CPU_USAGE"), "PRB-2");

        assertThat(sessions.findAll()).extracting(DiagnosticSession::getStatus)
                .containsExactlyInAnyOrder(DiagnosticStatus.RESOLVED, DiagnosticStatus.DETECTED);
    }

    @Test
    @DisplayName("Doubles from before are closed, the first one stays open, also when it runs again")
    void doublesFromBefore_AreClosed() {
        sessions.save(open("PRB-later", 1));
        sessions.save(open("PRB-first", 2));

        index.create();
        index.create();

        assertThat(sessions.findByProblemId("PRB-first").orElseThrow().getStatus()).isEqualTo(DiagnosticStatus.DIAGNOSED);
        assertThat(sessions.findByProblemId("PRB-later").orElseThrow().getStatus()).isEqualTo(DiagnosticStatus.FAILED);
        assertThat(service.createSession(alert("CPU_USAGE"), "PRB-new").getProblemId()).isEqualTo("PRB-first");
    }

    private static List<String> atTheSameMoment(Alarm alarm) {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(ALARMS)) {
            List<Future<String>> answers = IntStream.range(0, ALARMS)
                    .mapToObj(number -> threads.submit(() -> {
                        start.await();
                        return alarm.raise(number);
                    }))
                    .toList();
            start.countDown();
            return answers.stream().map(OpenSessionIndexTest::get).toList();
        }
    }

    private static String get(Future<String> answer) {
        try {
            return answer.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("an alarm got no session", e);
        }
    }

    private interface Alarm {
        String raise(int number);
    }

    private static AlertEvent alert(String metric) {
        return AlertEvent.builder().stationId(1L).stationName("Tower 1").metricType(metric)
                .metricValue(97.0).threshold(90.0).severity("CRITICAL").message("too hot").build();
    }

    private static DiagnosticSession open(String problemId, int hoursOld) {
        DiagnosticSession session = new DiagnosticSession(
                problemId, 1L, "Tower 1", "hardware", "critical", "CPU_OVERHEAT", "too hot");
        session.setStatus(DiagnosticStatus.DIAGNOSED);
        session.setCreatedAt(LocalDateTime.now().minusHours(hoursOld));
        return session;
    }
}
