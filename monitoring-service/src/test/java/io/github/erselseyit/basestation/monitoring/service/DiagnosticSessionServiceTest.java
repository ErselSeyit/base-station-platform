package io.github.erselseyit.basestation.monitoring.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.OptimisticLockingFailureException;

import io.github.erselseyit.basestation.common.dto.DiagnosticResolutionEvent;
import io.github.erselseyit.basestation.common.dto.DiagnosticResponse;
import io.github.erselseyit.basestation.monitoring.model.DiagnosticSession;
import io.github.erselseyit.basestation.monitoring.model.DiagnosticStatus;
import io.github.erselseyit.basestation.monitoring.repository.DiagnosticSessionRepository;

/**
 * A repair counts when its result is known, not when it was sent.
 *
 * <p>Counting means three things: the problem is closed, the alarm of the operator disappears, and the platform trusts
 * this repair more (or less) from then on.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("When a repair counts")
class DiagnosticSessionServiceTest {

    @Mock
    private DiagnosticSessionRepository sessions;

    @Mock
    private LearningPatternService learning;

    @Mock
    private RabbitTemplate messages;

    private DiagnosticSessionService service;

    @BeforeEach
    void setUp() {
        service = new DiagnosticSessionService(sessions, learning, messages, new DiagnosticProblemCodeMapper());
        lenient().when(sessions.save(any())).then(returnsFirstArg());
    }

    @Test
    @DisplayName("A repair that was sent stays open and counts for nothing yet")
    void sentRepair_StaysOpen() {
        DiagnosticSession session = session(DiagnosticStatus.DETECTED, 0);
        when(sessions.findByProblemId("PROB-1")).thenReturn(Optional.of(session));

        service.recordDiagnosis("PROB-1", diagnosis("low", 0.95));

        assertThat(session.getStatus()).isEqualTo(DiagnosticStatus.APPLIED);
        assertThat(session.isAutoApplied()).isTrue();
        assertThat(session.getFeedback()).isNull();
        verify(learning, never()).updateLearningPattern(any(), anyBoolean(), any());
        verifyNoInteractions(messages);
    }

    @ParameterizedTest(name = "worked: {0}")
    @CsvSource({ "true, RESOLVED, 5", "false, FAILED, 1" })
    @DisplayName("Its result closes the problem, counts once and is announced")
    void result_ClosesAndCounts(boolean worked, DiagnosticStatus expected, int rating) {
        DiagnosticSession session = session(DiagnosticStatus.APPLIED, 1);
        when(sessions.findById("s-1")).thenReturn(Optional.of(session));

        service.submitFeedback("s-1", worked, rating, null, "answer of the tower", "system-healing");

        assertThat(session.getStatus()).isEqualTo(expected);
        assertThat(session.getFeedback().getActualOutcome()).isEqualTo("answer of the tower");
        verify(learning).updateLearningPattern(session, worked, rating);
        ArgumentCaptor<DiagnosticResolutionEvent> announced = ArgumentCaptor.forClass(DiagnosticResolutionEvent.class);
        verify(messages).convertAndSend(anyString(), anyString(), announced.capture());
        assertThat(announced.getValue().wasEffective()).isEqualTo(worked);
    }

    @Test
    @DisplayName("Without a result it is closed as failed after a while, and nobody learns from it")
    void repairWithoutResult_IsClosed() {
        DiagnosticSession forgotten = session(DiagnosticStatus.APPLIED, 16);
        DiagnosticSession onItsWay = session(DiagnosticStatus.APPLIED, 14);
        open(DiagnosticStatus.APPLIED, forgotten, onItsWay);

        service.cleanupStaleSessions();

        assertThat(forgotten.getStatus()).isEqualTo(DiagnosticStatus.FAILED);
        assertThat(onItsWay.getStatus()).isEqualTo(DiagnosticStatus.APPLIED);
        verifyNoInteractions(learning, messages);
    }

    @Test
    @DisplayName("A problem without a diagnosis is still closed after two minutes")
    void problemWithoutDiagnosis_IsClosed() {
        DiagnosticSession stuck = session(DiagnosticStatus.DETECTED, 3);
        DiagnosticSession fresh = session(DiagnosticStatus.DETECTED, 1);
        open(DiagnosticStatus.DETECTED, stuck, fresh);

        service.cleanupStaleSessions();

        assertThat(stuck.getStatus()).isEqualTo(DiagnosticStatus.FAILED);
        assertThat(fresh.getStatus()).isEqualTo(DiagnosticStatus.DETECTED);
    }

    @ParameterizedTest(name = "{0} risk, {1} sure")
    @CsvSource({ "high, 0.99", "medium, 0.94", "low, 0.89" })
    @DisplayName("A risky or unsure repair waits for a person, however long that takes")
    void riskyRepair_WaitsForAPerson(String risk, double confidence) {
        DiagnosticSession session = session(DiagnosticStatus.DETECTED, 60);
        when(sessions.findByProblemId("PROB-1")).thenReturn(Optional.of(session));

        service.recordDiagnosis("PROB-1", diagnosis(risk, confidence));
        service.cleanupStaleSessions();

        assertThat(session.getStatus()).isEqualTo(DiagnosticStatus.DIAGNOSED);
        verify(sessions, never()).findByStatusOrderByCreatedAtDesc(DiagnosticStatus.DIAGNOSED);
    }

    @Test
    @DisplayName("A repair that a person applied waits for their word, however long that takes")
    void repairAppliedByAPerson_WaitsForTheirWord() {
        DiagnosticSession session = session(DiagnosticStatus.DIAGNOSED, 60);
        when(sessions.findById("s-1")).thenReturn(Optional.of(session));

        service.markApplied("s-1");
        service.cleanupStaleSessions();

        assertThat(session.getStatus()).isEqualTo(DiagnosticStatus.PENDING_CONFIRMATION);
        verify(sessions, never()).findByStatusOrderByCreatedAtDesc(DiagnosticStatus.PENDING_CONFIRMATION);
        verifyNoInteractions(learning);
    }

    @Test
    @DisplayName("A diagnosis is not lost when another alarm changes the problem at the same moment")
    void diagnosis_SurvivesAnAlarmAtTheSameMoment() {
        DiagnosticSession asItIsNow = session(DiagnosticStatus.DETECTED, 0);
        when(sessions.findByProblemId("PROB-1"))
                .thenReturn(Optional.of(session(DiagnosticStatus.DETECTED, 0)), Optional.of(asItIsNow));
        changedOnceMeanwhile();

        service.recordDiagnosis("PROB-1", diagnosis("low", 0.95));

        assertThat(asItIsNow.getStatus()).isEqualTo(DiagnosticStatus.APPLIED);
        assertThat(asItIsNow.getAiSolution().getAction()).isEqualTo("cool the unit");
    }

    @Test
    @DisplayName("A result is not lost either, and still counts once")
    void result_SurvivesAnAlarmAtTheSameMoment() {
        DiagnosticSession asItIsNow = session(DiagnosticStatus.APPLIED, 1);
        when(sessions.findById("s-1"))
                .thenReturn(Optional.of(session(DiagnosticStatus.APPLIED, 1)), Optional.of(asItIsNow));
        changedOnceMeanwhile();

        service.submitFeedback("s-1", true, 5, null, "answer of the tower", "system-healing");

        assertThat(asItIsNow.getStatus()).isEqualTo(DiagnosticStatus.RESOLVED);
        verify(learning).updateLearningPattern(asItIsNow, true, 5);
        verifyNoMoreInteractions(learning);
    }

    private void changedOnceMeanwhile() {
        when(sessions.save(any()))
                .thenThrow(new OptimisticLockingFailureException("changed meanwhile")).then(returnsFirstArg());
    }

    private void open(DiagnosticStatus status, DiagnosticSession... found) {
        lenient().when(sessions.findByStatusOrderByCreatedAtDesc(any())).thenReturn(List.of());
        when(sessions.findByStatusOrderByCreatedAtDesc(status)).thenReturn(List.of(found));
    }

    private static DiagnosticSession session(DiagnosticStatus status, int minutesOld) {
        DiagnosticSession session = new DiagnosticSession(
                "PROB-1", 1L, "Tower 1", "hardware", "critical", "CPU_OVERHEAT", "too hot");
        session.setId("s-1");
        session.setStatus(status);
        session.setCreatedAt(LocalDateTime.now().minusMinutes(minutesOld));
        return session;
    }

    private static DiagnosticResponse diagnosis(String risk, double confidence) {
        return DiagnosticResponse.builder()
                .problemId("PROB-1").action("cool the unit").riskLevel(risk).confidence(confidence).build();
    }
}
