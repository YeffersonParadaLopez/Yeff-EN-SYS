package hn.yeff.academic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AcademicFlowTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    private static final String GROUPS = "/api/teacher/groups";
    private static final String LESSONS = "/api/student/lessons";
    private static final String ATTEMPTS = "/api/student/attempts/";
    private final RequestPostProcessor teacher = user("profesor").roles("TEACHER");
    private final RequestPostProcessor student = user("alumna").roles("STUDENT");

    private JsonNode read(RequestPostProcessor auth, String path) throws Exception {
        var response = mvc.perform(get(path).with(auth)).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode write(RequestPostProcessor auth, String path, Object body, int expected) throws Exception {
        var request = post(path).with(auth).with(csrf());
        if (body != null) request.contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private long group(String name, String username) throws Exception {
        write(teacher, GROUPS, Map.of("name", name), 204);
        var groups = read(teacher, GROUPS);
        long id = groups.get(groups.size() - 1).get("id").asLong();
        write(teacher, GROUPS + "/" + id + "/students", Map.of("username", username,
                "displayName", "Estudiante de prueba", "password", UUID.randomUUID().toString()), 204);
        return id;
    }

    private Map<String, Object> lesson(int count) {
        var questions = IntStream.range(0, 10).mapToObj(i -> Map.of(
                "prompt", "Saludo " + i, "topic", "Saludos",
                "answers", List.of("Hello", "Hi"), "explanation", "Hello equivale a hola.")).toList();
        return Map.of("title", "Prueba", "questions", questions, "questionsPerAttempt", count);
    }

    private JsonNode start(String path) throws Exception {
        return write(student, path, null, 200);
    }

    private Map<String, Object> submitAnswers(JsonNode exam, int wrong) {
        var answers = new ArrayList<Map<String, Object>>();
        for (var q : exam.get("questions")) {
            answers.add(Map.of("questionId", q.get("id"), "answer", wrong-- > 0 ? "Bye" : "Hi"));
        }
        return Map.of("answers", answers);
    }

    private void practice(JsonNode activity) throws Exception {
        String path = ATTEMPTS + activity.get("attemptId") + "/answer";
        int remaining = activity.get("questions").size();
        for (var q : activity.get("questions")) {
            var body = Map.of("questionId", q.get("id"), "answer", " hi ");
            var result = write(student, path, body, 200);
            assertThat(result.path("correct").asBoolean()).isTrue();
            assertThat(result.path("expected").asText()).isEqualTo("Hello");
            assertThat(result.path("finished").asBoolean()).isEqualTo(--remaining == 0);
            assertThat(write(student, path, body, 200)).isEqualTo(result);
        }
    }

    @Test
    void fullJourneyChecksIsolationGradingReviewAndIdempotentDelivery() throws Exception {
        long group = group("Clase de prueba", "alumna");
        group("Otra clase", "otro");
        var other = user("otro").roles("STUDENT");
        var publish = GROUPS + "/" + group + "/lessons";
        write(teacher, publish, lesson(11), 400);
        assertThat(read(student, LESSONS).size()).isZero();
        write(teacher, publish, lesson(5), 204);
        assertThat(read(other, LESSONS).size()).isZero();
        JsonNode lesson = read(student, LESSONS).get(0);
        assertThat(lesson.get("position").asInt()).isEqualTo(1);
        String path = LESSONS + "/" + lesson.get("id") + "/start";
        write(other, path, null, 404);
        var first = start(path);
        assertThat(first.get("mode").asText()).isEqualTo("PRACTICE");
        assertThat(start(path)).isEqualTo(first);
        practice(first);

        var exam = start(path);
        assertThat(exam.get("mode").asText()).isEqualTo("EXAM");
        assertThat(exam.toString()).doesNotContain("answers", "topic", "explanation", "Hello");
        for (var q : exam.get("questions")) {
            assertThat(first.get("questions")).doesNotContain(q);
        }
        String attempt = ATTEMPTS + exam.get("attemptId");
        var firstQuestion = exam.at("/questions/0/id");
        var one = Map.of("questionId", firstQuestion, "answer", "Hi");
        write(student, attempt + "/answer", one, 409);
        write(student, attempt + "/submit", Map.of("answers", List.of(one)), 400);
        write(student, attempt + "/submit", Map.of("answers", List.of(one, one)), 400);
        write(other, attempt + "/submit", submitAnswers(exam, 0), 404);
        String review = attempt + "/questions/" + firstQuestion + "/review";
        write(other, review, null, 404);
        JsonNode result = write(student, attempt + "/submit", submitAnswers(exam, 2), 200);
        assertThat(result.path("passed").asBoolean()).isFalse();
        assertThat(result.path("correct").asInt()).isEqualTo(3);
        assertThat(write(student, attempt + "/submit", submitAnswers(exam, 2), 200)).isEqualTo(result);
        write(student, attempt + "/submit", submitAnswers(exam, 0), 409);

        var reinforcement = start(path);
        assertThat(reinforcement.path("mode").asText()).isEqualTo("REINFORCEMENT");
        assertThat(reinforcement.path("questions").size()).isEqualTo(2);
        assertThat(start(path)).isEqualTo(reinforcement);
        practice(reinforcement);
        var retry = start(path);
        assertThat(retry.path("mode").asText()).isEqualTo("EXAM");
        for (var q : retry.get("questions")) {
            assertThat(exam.get("questions")).doesNotContain(q);
        }
        var grade = write(student, ATTEMPTS + retry.get("attemptId") + "/submit", submitAnswers(retry, 1), 200);
        assertThat(grade.path("passed").asBoolean()).isTrue();
        assertThat(grade.path("correct").asInt()).isEqualTo(4);
        write(student, path, null, 409);
        var before = read(student, LESSONS);
        assertThat(before.at("/0/status").asText()).isEqualTo("PASSED");
        write(student, review, null, 204);
        write(student, review, null, 204);
        assertThat(read(student, LESSONS)).isEqualTo(before);

        var dashboard = read(teacher, GROUPS).get(0);
        assertThat(dashboard.at("/students/0/results").size()).isEqualTo(2);
        assertThat(dashboard.at("/students/0/passed").asInt()).isEqualTo(1);
        assertThat(dashboard.at("/students/0/progress").asInt()).isEqualTo(3);
        assertThat(dashboard.get("reviews").size()).isEqualTo(1);
        write(teacher, "/api/teacher/reviews/" + dashboard.at("/reviews/0/id") + "/resolve", null, 204);
        assertThat(read(teacher, GROUPS).at("/0/reviews").size()).isZero();
    }

    @Test
    void dashboardFollowsDeliveryTimeWhenTwoExamsAreFinishedInReverseOrder() throws Exception {
        long group = group("Clase con dos sesiones", "alumna");
        String publish = GROUPS + "/" + group + "/lessons";
        write(teacher, publish, lesson(1), 204);
        write(teacher, publish, lesson(1), 204);
        var lessons = read(student, LESSONS);
        String pathA = LESSONS + "/" + lessons.at("/0/id") + "/start";
        String pathB = LESSONS + "/" + lessons.at("/1/id") + "/start";
        practice(start(pathA));
        practice(start(pathB));
        var examA = start(pathA);
        var examB = start(pathB);
        write(student, ATTEMPTS + examB.get("attemptId") + "/submit", submitAnswers(examB, 1), 200);
        // H2 puede usar el mismo CURRENT_TIMESTAMP durante toda la transacción de prueba.
        db.update("UPDATE learning_attempt SET finished_at = ? WHERE id = ?",
                OffsetDateTime.parse("2020-01-01T00:00:00Z"), examB.get("attemptId").asLong());
        write(student, ATTEMPTS + examA.get("attemptId") + "/submit", submitAnswers(examA, 0), 200);

        var results = read(teacher, GROUPS).at("/0/students/0/results");
        assertThat(results.size()).isEqualTo(2);
        assertThat(results.at("/0/attemptId")).isEqualTo(examB.get("attemptId"));
        assertThat(results.at("/0/correct").asInt()).isZero();
        assertThat(results.at("/1/attemptId")).isEqualTo(examA.get("attemptId"));
        assertThat(results.at("/1/correct").asInt()).isEqualTo(1);
    }

    @Test
    void templateIsRestrictedAndPublishable() throws Exception {
        String endpoint = "/api/teacher/template";
        mvc.perform(get(endpoint).with(student)).andExpect(status().isForbidden());
        long id = group("Clase con plantilla", "alumna");
        var template = read(teacher, endpoint);
        write(teacher, GROUPS + "/" + id + "/lessons", template, 204);
        assertThat(read(student, LESSONS).at("/0/questionCount").asInt())
                .isEqualTo(template.get("questionsPerAttempt").asInt());
    }
}
