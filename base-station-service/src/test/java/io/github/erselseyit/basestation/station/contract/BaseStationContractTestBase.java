package io.github.erselseyit.basestation.station.contract;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.github.erselseyit.basestation.common.constants.HttpHeaders;
import io.github.erselseyit.basestation.common.constants.SecurityConstants;
import io.github.erselseyit.basestation.common.security.Roles;
import io.github.erselseyit.basestation.station.dto.BaseStationDTO;
import io.github.erselseyit.basestation.station.model.StationStatus;
import io.github.erselseyit.basestation.station.model.StationType;
import io.github.erselseyit.basestation.station.repository.BaseStationRepository;
import io.github.erselseyit.basestation.station.service.BaseStationService;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.specification.RequestSpecification;

/**
 * Base class for the tests that Spring Cloud Contract generates.
 *
 * <p>Starts the service on a real port and calls it over HTTP. Every request
 * carries what the API gateway sends after it has checked a login, so the
 * contracts are tested with the service's own security switched on.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {ContractTestApplication.class},
        properties = {
                "spring.main.allow-bean-definition-overriding=true",
                "spring.profiles.active=contract-test"
        })
public abstract class BaseStationContractTestBase {

    /** New for every run: only the service and these tests need to share it. */
    private static final String INTERNAL_SECRET = UUID.randomUUID().toString();
    private static final String GATEWAY_USER = "contract-test";

    @LocalServerPort
    private int port;

    @Autowired
    private BaseStationRepository repository;

    @Autowired
    private BaseStationService service;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:contractdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL");
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.jpa.show-sql", () -> "false");
        registry.add("spring.cache.type", () -> "none");
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("monitoring.service.url", () -> "http://localhost:8082");
        registry.add("security.internal.secret", () -> INTERNAL_SECRET);
    }

    @BeforeEach
    public void setUp() {
        RestAssured.baseURI = "http://localhost";
        RestAssured.port = port;
        RestAssured.requestSpecification = signedLikeTheGateway();

        repository.deleteAll();
        // The contracts ask for station 1, so every test counts from 1 again.
        jdbcTemplate.execute("ALTER TABLE base_stations ALTER COLUMN id RESTART WITH 1");
        seedTestData();
    }

    @AfterEach
    public void tearDown() {
        RestAssured.reset();
    }

    private static RequestSpecification signedLikeTheGateway() {
        String payload = GATEWAY_USER + ":" + Roles.OPERATOR + ":" + System.currentTimeMillis();
        return new RequestSpecBuilder()
                .addHeader(HttpHeaders.HEADER_USER_NAME, GATEWAY_USER)
                .addHeader(HttpHeaders.HEADER_USER_ROLE, Roles.OPERATOR)
                .addHeader(HttpHeaders.HEADER_INTERNAL_AUTH, sign(payload) + "." + payload)
                .build();
    }

    private static String sign(String payload) {
        try {
            Mac hmac = Mac.getInstance(SecurityConstants.HMAC_ALGORITHM);
            hmac.init(new SecretKeySpec(
                    INTERNAL_SECRET.getBytes(StandardCharsets.UTF_8), SecurityConstants.HMAC_ALGORITHM));
            return HexFormat.of().formatHex(hmac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not sign the test request", e);
        }
    }

    private void seedTestData() {
        BaseStationDTO station1 = BaseStationDTO.builder()
                .stationName("BS-001")
                .location("Downtown NYC")
                .latitude(40.7128)
                .longitude(-74.0060)
                .stationType(StationType.MACRO_CELL)
                .status(StationStatus.ACTIVE)
                .powerConsumption(1500.0)
                .build();
        service.createStation(station1);

        BaseStationDTO station2 = BaseStationDTO.builder()
                .stationName("BS-002")
                .location("Midtown NYC")
                .latitude(40.7580)
                .longitude(-73.9855)
                .stationType(StationType.MICRO_CELL)
                .status(StationStatus.ACTIVE)
                .powerConsumption(800.0)
                .build();
        service.createStation(station2);

        BaseStationDTO station3 = BaseStationDTO.builder()
                .stationName("BS-003")
                .location("Brooklyn")
                .latitude(40.6782)
                .longitude(-73.9442)
                .stationType(StationType.SMALL_CELL)
                .status(StationStatus.MAINTENANCE)
                .powerConsumption(500.0)
                .build();
        service.createStation(station3);
    }
}
