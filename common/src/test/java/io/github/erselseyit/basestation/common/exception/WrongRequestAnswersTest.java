package io.github.erselseyit.basestation.common.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_PLAIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Max;

/**
 * A mistake in the request is the caller's and gets a 4xx answer that says what
 * is wrong. Only a mistake of the server gets a 500, without any details.
 */
@DisplayName("Answers to wrong requests")
class WrongRequestAnswersTest {

    enum Type { MACRO_CELL, SMALL_CELL }

    record Station(String name, Type type) {}

    record Position(@Max(90) double lat) {}

    @RestController
    static class StationController {

        @GetMapping("/stations/{id}")
        String get(@PathVariable long id) {
            return "station " + id;
        }

        @PostMapping(value = "/stations", consumes = "application/json")
        String create(@RequestBody Station station) {
            return station.name();
        }

        @GetMapping("/near")
        String near(@RequestParam double lat) {
            var mistakes = Validation.buildDefaultValidatorFactory().getValidator().validate(new Position(lat));
            if (!mistakes.isEmpty()) {
                throw new ConstraintViolationException(mistakes);
            }
            return "near " + lat;
        }

        @GetMapping("/recent")
        String recent(@RequestParam @Max(100) int limit) {
            return "recent " + limit;
        }

        @GetMapping("/admins-only")
        String adminsOnly() {
            throw new AccessDeniedException("only for ROLE_ADMIN");
        }

        @GetMapping("/broken")
        String broken() {
            throw new IllegalStateException("cannot reach 10.0.0.5");
        }
    }

    @RestControllerAdvice
    static class Handler extends BaseGlobalExceptionHandler {}

    private final MockMvc mockMvc = standaloneSetup(new StationController()).setControllerAdvice(new Handler()).build();

    static Stream<Arguments> wrongRequests() {
        return Stream.of(
                Arguments.of("a word instead of a number", get("/stations/abc"), 400, "id"),
                Arguments.of("a missing value", get("/near"), 400, "lat"),
                Arguments.of("a value out of range", get("/near?lat=100"), 400, "lat=must be less than or equal to 90"),
                Arguments.of("a parameter out of range", get("/recent?limit=101"), 400, "limit=must be less than or equal to 100"),
                Arguments.of("broken JSON", post("/stations").contentType(APPLICATION_JSON).content("{\"name\":"), 400, "read"),
                Arguments.of("an unknown type", post("/stations").contentType(APPLICATION_JSON).content("{\"type\": \"NOPE\"}"), 400, "read"),
                Arguments.of("text instead of JSON", post("/stations").contentType(TEXT_PLAIN).content("hello"), 415, "text/plain"),
                Arguments.of("an unknown path", get("/nothing"), 404, "nothing"),
                Arguments.of("the wrong method", patch("/stations/1"), 405, "PATCH"),
                Arguments.of("a role that is not enough", get("/admins-only"), 403, "role"));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("wrongRequests")
    void saysWhatIsWrong(String mistake, RequestBuilder request, int expectedStatus, String expectedDetails) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.details", containsString(expectedDetails)))
                .andExpect(jsonPath("$.errorId").isNotEmpty())
                .andExpect(content().string(not(containsString("basestation"))));
    }

    @Test
    @DisplayName("Names the methods that a path does have")
    void wrongMethodNamesTheRightOnes() throws Exception {
        mockMvc.perform(patch("/stations/1"))
                .andExpect(header().string("Allow", containsString("GET")));
    }

    @Test
    @DisplayName("Keeps the cause of a server error to itself")
    void serverErrorStaysSilent() throws Exception {
        mockMvc.perform(get("/broken"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(not(containsString("10.0.0.5"))));
    }
}
