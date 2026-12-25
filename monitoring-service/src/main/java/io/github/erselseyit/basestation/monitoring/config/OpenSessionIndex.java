package io.github.erselseyit.basestation.monitoring.config;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import io.github.erselseyit.basestation.monitoring.model.DiagnosticSession;
import io.github.erselseyit.basestation.monitoring.model.DiagnosticStatus;
import io.github.erselseyit.basestation.monitoring.model.SolutionFeedback;

/**
 * Makes sure that a station has only one open session per problem.
 *
 * <p>One fault often raises several alarms at the same moment, for example for processor load and temperature.
 * Without this rule each of them opens a session. The tower then gets the same repair twice and refuses the second
 * one, because the fault is already gone, and a repair that worked looks like one that failed.
 *
 * <p>The index is created here because {@code auto-index-creation} is off, see {@link LearnedPatternMigration}.
 */
@Component
public class OpenSessionIndex {

    private static final Logger log = LoggerFactory.getLogger(OpenSessionIndex.class);

    private static final Criteria OPEN = Criteria.where("status").in(List.of(DiagnosticStatus.DETECTED,
            DiagnosticStatus.DIAGNOSED, DiagnosticStatus.APPLIED, DiagnosticStatus.PENDING_CONFIRMATION));

    private final MongoTemplate database;

    public OpenSessionIndex(MongoTemplate database) {
        this.database = database;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void create() {
        try {
            closeDuplicates();
            database.indexOps(DiagnosticSession.class).createIndex(new Index()
                    .named("one_open_session_per_problem")
                    .on("stationId", Sort.Direction.ASC)
                    .on("problemCode", Sort.Direction.ASC)
                    .unique()
                    .partial(PartialIndexFilter.of(OPEN)));
            log.info("Ensured one open diagnostic session per station and problem");
        } catch (Exception e) {
            log.error("Failed to create the unique index on open diagnostic sessions: {}", e.getMessage(), e);
        }
    }

    /** The index cannot be created while there are duplicates. The oldest session stays open. */
    private void closeDuplicates() {
        Set<String> open = new HashSet<>();
        for (DiagnosticSession session : database.find(
                Query.query(OPEN).with(Sort.by("createdAt")), DiagnosticSession.class)) {
            if (!open.add(session.getStationId() + "/" + session.getProblemCode())) {
                session.markFailed(new SolutionFeedback(false, 0, "This problem was already open",
                        "Closed as a duplicate", "SYSTEM_CLEANUP"));
                database.save(session);
                log.warn("Closed duplicate diagnostic session {}", session.getProblemId());
            }
        }
    }
}
