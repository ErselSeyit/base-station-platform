package io.github.erselseyit.basestation.monitoring.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.github.erselseyit.basestation.monitoring.model.LearnedPattern;
import io.github.erselseyit.basestation.monitoring.support.MongoTestDatabase;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Learned patterns at startup")
class LearnedPatternMigrationTest {

    private MongoTemplate database;
    private LearnedPatternMigration migration;

    @BeforeEach
    void connect() {
        database = MongoTestDatabase.empty("patterns");
        migration = new LearnedPatternMigration(database);
    }

    @Test
    @DisplayName("A new installation refuses a second pattern for the same problem")
    void emptyDatabase_GetsTheUniqueIndex() {
        migration.deduplicatePatterns();
        database.insert(pattern(1));

        assertThatThrownBy(() -> database.insert(pattern(1))).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("Existing duplicates become one, also when it runs again")
    void duplicates_AreMerged() {
        database.insert(pattern(3));
        database.insert(pattern(4));

        migration.deduplicatePatterns();
        migration.deduplicatePatterns();

        assertThat(database.findAll(LearnedPattern.class)).singleElement()
                .extracting(LearnedPattern::getResolvedCount).isEqualTo(7);
        assertThatThrownBy(() -> database.insert(pattern(1))).isInstanceOf(DuplicateKeyException.class);
    }

    private static LearnedPattern pattern(int resolved) {
        LearnedPattern pattern = new LearnedPattern("FAN_FAILURE", "cooling");
        pattern.setResolvedCount(resolved);
        return pattern;
    }
}
