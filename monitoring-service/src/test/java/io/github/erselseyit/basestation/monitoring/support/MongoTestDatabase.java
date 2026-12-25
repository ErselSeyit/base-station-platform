package io.github.erselseyit.basestation.monitoring.support;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.testcontainers.mongodb.MongoDBContainer;

/**
 * A real MongoDB for tests that need no other part of the application.
 *
 * <p>All test classes share one container. Testcontainers removes it when the tests end.
 */
public final class MongoTestDatabase {

    /** Matches the mongo image used by docker-compose. */
    @SuppressWarnings("resource") // removed by Testcontainers
    private static final MongoDBContainer MONGO = new MongoDBContainer("mongo:8");

    static {
        MONGO.start();
    }

    private MongoTestDatabase() {
    }

    /** Opens the database with this name, without anything in it. */
    public static MongoTemplate empty(String name) {
        MongoTemplate database = new MongoTemplate(
                new SimpleMongoClientDatabaseFactory(MONGO.getConnectionString() + "/" + name));
        database.getDb().drop();
        return database;
    }

    public static <T> T repository(MongoTemplate database, Class<T> type) {
        return new MongoRepositoryFactory(database).getRepository(type);
    }
}
