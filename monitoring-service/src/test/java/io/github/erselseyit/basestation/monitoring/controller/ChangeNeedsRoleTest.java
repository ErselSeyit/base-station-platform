package io.github.erselseyit.basestation.monitoring.controller;

import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_NAME;
import static io.github.erselseyit.basestation.common.constants.HttpHeaders.HEADER_USER_ROLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.WebInvocationPrivilegeEvaluator;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import io.github.erselseyit.basestation.monitoring.config.SecurityConfig;
import io.github.erselseyit.basestation.monitoring.service.DiagnosticSessionService;
import io.github.erselseyit.basestation.monitoring.service.SONService;

/**
 * A login alone is enough to read, but not to change anything.
 *
 * <p>The results of repairs decide which repairs the platform trusts later on. If every user could store one, a failed
 * repair could be made to look like a success.
 */
@WebMvcTest({ SONController.class, DiagnosticController.class })
@Import(SecurityConfig.class)
@ActiveProfiles("test")
@DisplayName("Who may change something")
class ChangeNeedsRoleTest {

    private static final String RECOMMENDATIONS = """
            /api/v1/son                         | {"stationId": 1, "functionType": "MLB", "actionType": "shift"}
            /api/v1/son/rec-1/execute/start     | {}
            /api/v1/son/rec-1/execute/result    | {"success": true}
            """;
    private static final String DIAGNOSES = """
            /api/v1/diagnostics/s-1/command-result            | {"commandId": "c-1", "diagnosticSessionId": "s-1", "success": true}
            /api/v1/diagnostics/by-problem/p-1/healing-result | {"success": true}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WebInvocationPrivilegeEvaluator pathRules;

    @MockitoBean
    private SONService recommendations;

    @MockitoBean
    private DiagnosticSessionService sessions;

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = RECOMMENDATIONS + DIAGNOSES)
    @DisplayName("A normal user is refused")
    void normalUserIsRefused(String path, String body) throws Exception {
        send("USER", path, body).andExpect(status().isForbidden());
        verifyNoInteractions(recommendations, sessions);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = RECOMMENDATIONS + DIAGNOSES)
    @DisplayName("The platform's own services are let in")
    void servicesAreLetIn(String path, String body) throws Exception {
        when(recommendations.create(any())).thenAnswer(call -> call.getArgument(0));
        send("SERVICE", path, body).andExpect(status().is(not(HttpStatus.FORBIDDEN.value())));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = RECOMMENDATIONS)
    @DisplayName("Operators may add recommendations and record what came of them")
    void operatorsMayKeepRecommendations(String path, String body) throws Exception {
        when(recommendations.create(any())).thenAnswer(call -> call.getArgument(0));
        send("OPERATOR", path, body).andExpect(status().is(not(HttpStatus.FORBIDDEN.value())));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = DIAGNOSES)
    @DisplayName("Operators cannot store the result of a repair, they give feedback instead")
    void operatorsCannotStoreRepairResults(String path, String body) throws Exception {
        send("OPERATOR", path, body).andExpect(status().isForbidden());
        verifyNoInteractions(sessions);
    }

    @Test
    @DisplayName("Every address that changes something asks for a role")
    void everyChangeAsksForARole() {
        Authentication user = new TestingAuthenticationToken("user", null, "ROLE_USER");

        List<String> open = changes()
                .filter(change -> !change.namesARole())
                .filter(change -> pathRules.isAllowed("", change.path(), change.verb(), user))
                .map(change -> change.verb() + " " + change.path())
                .toList();

        assertThat(open).as("addresses any logged-in user could use").isEmpty();
    }

    private ResultActions send(String role, String path, String body) throws Exception {
        return mockMvc.perform(post(path)
                .header(HEADER_USER_NAME, "someone")
                .header(HEADER_USER_ROLE, role)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** All addresses of this service that are not only for reading. */
    private static Stream<Change> changes() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        return scanner.findCandidateComponents(SONController.class.getPackageName()).stream()
                .map(found -> ClassUtils.resolveClassName(found.getBeanClassName(), null))
                .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
                .flatMap(Change::of);
    }

    private record Change(String verb, String path, boolean namesARole) {

        static Stream<Change> of(Method method) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null) {
                return Stream.empty();
            }
            RequestMapping base = AnnotatedElementUtils.findMergedAnnotation(method.getDeclaringClass(), RequestMapping.class);
            PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
            String path = (first(base) + first(mapping)).replaceAll("\\{[^}]+}", "1");
            // An address without a fixed verb also accepts changes.
            RequestMethod[] verbs = mapping.method().length == 0 ? RequestMethod.values() : mapping.method();
            return Arrays.stream(verbs)
                    .filter(verb -> verb != RequestMethod.GET)
                    .map(verb -> new Change(verb.name(), path, rule != null && rule.value().contains("Role(")));
        }

        private static String first(RequestMapping mapping) {
            return mapping == null || mapping.path().length == 0 ? "" : mapping.path()[0];
        }
    }
}
