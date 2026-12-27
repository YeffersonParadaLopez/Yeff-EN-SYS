package hn.yeff.academic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin transacción de prueba, para comprobar las confirmaciones y reversiones reales de la API. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:content-tests;MODE=Oracle;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class ContentFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    private static final String GROUPS = "/api/teacher/groups";
    private static final String EDIT = "/api/teacher/lessons/";
    private static final String LESSONS = "/api/student/lessons";
    private static final String ATTEMPTS = "/api/student/attempts/";
    private final RequestPostProcessor teacher = user("profesor").roles("TEACHER");
    private RequestPostProcessor current;
    private String group;
    private String block;
    private long groupId;

    @BeforeEach
    void setup() throws Exception {
        write(teacher, GROUPS, Map.of("name", UUID.randomUUID().toString()), 204);
        var groups = read(teacher, GROUPS);
        groupId = groups.get(groups.size() - 1).get("id").asLong();
        group = GROUPS + "/" + groupId;
        block = group + "/blocks/1";
        current = enroll(group);
    }

    private RequestPostProcessor enroll(String base) throws Exception {
        String name = UUID.randomUUID().toString();
        write(teacher, base + "/students", Map.of("username", name,
                "displayName", "Demo", "password", UUID.randomUUID().toString()), 204);
        return user(name).roles("STUDENT");
    }

    private JsonNode read(RequestPostProcessor actor, String path) throws Exception {
        var response = mvc.perform(get(path).with(actor)).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode write(RequestPostProcessor actor, String path, Object content, int expected) throws Exception {
        var request = post(path).with(actor).with(csrf());
        if (content != null) request.contentType(APPLICATION_JSON).content(json.writeValueAsBytes(content));
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private Map<String,Object> draft(String title) {
        return Map.of("title", title, "instructions", "Leé con atención.",
                "questions", List.of(Map.of("type", "CHOICE", "section", "Repaso", "prompt", "Elegí la forma correcta.",
                        "topic", "Saludos", "answers", List.of("Hello"), "options", List.of("Hello", "Bye"),
                        "explanation", "Saludá al llegar.", "commonErrors", List.of(
                                Map.of("answer", "Bye", "explanation", "Bye es una despedida.")))),
                "examQuestions", List.of(Map.of("type", "OPEN", "prompt", "Escribí un saludo.",
                        "topic", "Saludos", "answers", List.of("Hello"), "explanation", "Usá Hello.",
                        "punctuationSensitive", false)));
    }

    private long createPublished() throws Exception {
        write(teacher, group + "/lessons", draft("Versión original"), 204);
        return read(current, LESSONS).at("/0/id").asLong();
    }

    private JsonNode start(long lesson) throws Exception {
        return write(current, LESSONS + "/" + lesson + "/start", null, 200);
    }

    private JsonNode practice(long lesson) throws Exception {
        var practice = start(lesson);
        assertThat(practice.at("/questions/0/type").asText()).isEqualTo("CHOICE");
        assertThat(practice.at("/questions/0/options").size()).isEqualTo(2);
        var result = write(current, ATTEMPTS + practice.get("attemptId") + "/answer",
                Map.of("questionId", practice.at("/questions/0/id"), "answer", "Bye"), 200);
        assertThat(result.path("explanation").asText()).isEqualTo("Bye es una despedida.");
        return start(lesson);
    }

    private JsonNode submit(JsonNode exam, String answer, int code) throws Exception {
        var item = Map.of("questionId", exam.at("/questions/0/id"), "answer", answer);
        return write(current, ATTEMPTS + exam.get("attemptId") + "/submit", Map.of("answers", List.of(item)), code);
    }

    private String decision(JsonNode exam) {
        return "/api/teacher/attempts/" + exam.get("attemptId") + "/questions/" + exam.at("/questions/0/id") + "/decide";
    }

    @Test
    void draftsStayPrivateAndAnExistingStudentRemainsOnTheOriginalPublication() throws Exception {
        var created = write(teacher, block + "/drafts", Map.of("title", "Borrador", "questions", List.of()), 200);
        long id = created.get("id").asLong();
        String path = EDIT + id;
        assertThat(read(current, LESSONS).size()).isZero();
        write(teacher, path + "/publish", null, 400);
        write(teacher, path + "/draft", draft("Primera"), 204);
        write(teacher, path + "/publish", null, 204);
        var exam = practice(id);
        assertThat(exam.at("/questions/0/type").asText()).isEqualTo("OPEN");
        write(teacher, path + "/draft", draft("Segunda"), 204);
        assertThat(read(teacher, path + "/draft").get("title").asText()).isEqualTo("Segunda");
        write(teacher, path + "/publish", null, 204);
        assertThat(read(teacher, path + "/versions").size()).isEqualTo(2);
        assertThat(read(teacher, path + "/versions/1").get("title").asText()).isEqualTo("Primera");
        assertThat(read(enroll(group), LESSONS).at("/0/title").asText()).isEqualTo("Segunda");
        assertThat(read(current, LESSONS).at("/0/title").asText()).isEqualTo("Primera");
        assertThat(submit(exam, "hello!", 200).get("passed").asBoolean()).isTrue();
        assertThat(read(current, LESSONS).at("/0/results/0/version").asInt()).isEqualTo(1);
    }

    @Test
    void blocksChangeVisibilityAndCopiesAreIndependentAcrossGroups() throws Exception {
        long id = createPublished();
        var original = start(id);
        write(teacher, group + "/blocks", Map.of("title", "Otro bloque"), 204);
        write(teacher, group + "/blocks/2/rename", Map.of("title", "Segunda unidad"), 204);
        write(teacher, block + "/archive", null, 409);
        write(teacher, group + "/blocks/2/activate", null, 204);
        assertThat(read(current, LESSONS).size()).isZero();
        assertThat(read(current, "/api/student/blocks").at("/1/active").asBoolean()).isTrue();
        write(current, LESSONS + "/" + id + "/start", null, 404);
        write(teacher, block + "/archive", null, 204);
        write(teacher, block + "/activate", null, 409);
        write(teacher, block + "/restore", null, 204);
        write(teacher, block + "/activate", null, 204);
        assertThat(start(id)).isEqualTo(original);

        write(teacher, GROUPS, Map.of("name", UUID.randomUUID().toString()), 204);
        var groups = read(teacher, GROUPS);
        long target = groups.get(groups.size() - 1).get("id").asLong();
        var copy = write(teacher, EDIT + id + "/duplicate", Map.of("groupId", target, "blockNo", 1), 200);
        var copied = EDIT + copy.get("id");
        write(teacher, copied + "/draft", draft("Copia modificada"), 204);
        write(teacher, copied + "/publish", null, 204);
        assertThat(read(teacher, EDIT + id + "/draft").get("title").asText()).isEqualTo("Versión original");
        write(current, LESSONS + "/" + copy.get("id") + "/start", null, 404);
        write(teacher, EDIT + id + "/archive", null, 204);
        assertThat(read(current, LESSONS).size()).isZero();
        write(teacher, EDIT + id + "/restore", null, 204);
        assertThat(start(id)).isEqualTo(original);
    }

    @Test
    void bulkImportRollsBackOnFailureAndCanReorderACompleteBlock() throws Exception {
        var bad = Map.of("title", "Incompleta", "questions", List.of());
        write(teacher, block + "/import", Map.of("lessons", List.of(draft("Bien"), bad), "publish", true), 400);
        assertThat(read(teacher, block + "/lessons").size()).isZero();
        var bulk = java.util.stream.IntStream.rangeClosed(1, 30).mapToObj(n -> draft("Sesión " + n)).toList();
        write(teacher, block + "/import", Map.of("lessons", bulk, "publish", true), 204);
        var catalog = read(teacher, block + "/lessons");
        assertThat(catalog.size()).isEqualTo(30);
        write(teacher, EDIT + catalog.at("/29/id") + "/move", Map.of("position", 1), 204);
        assertThat(read(current, LESSONS).at("/0/title").asText()).isEqualTo("Sesión 30");
        write(teacher, block + "/drafts", draft("No cabe"), 409);
    }

    @Test
    void openResponseWaitsForDecisionAndPromotionPreservesOldQuestions() throws Exception {
        long id = createPublished();
        var original = current;
        var exam = practice(id);
        assertThat(submit(exam, "Howdy", 200).get("pending").asBoolean()).isTrue();
        assertThat(read(current, LESSONS).at("/0/status").asText()).isEqualTo("REVIEW_PENDING");
        assertThat(read(current, LESSONS).at("/0/results").size()).isZero();
        assertThat(read(teacher, group + "/pending").at("/0/answer").asText()).isEqualTo("Howdy");
        write(current, LESSONS + "/" + id + "/start", null, 409);
        write(teacher, decision(exam), Map.of("accept", true, "addVariant", true), 204);
        assertThat(read(teacher, group + "/pending").size()).isZero();
        assertThat(read(original, LESSONS).at("/0/status").asText()).isEqualTo("PASSED");
        assertThat(read(teacher, EDIT + id + "/versions/1").at("/examQuestions/0/answers").size()).isEqualTo(1);
        current = enroll(group);
        assertThat(submit(practice(id), "Howdy", 200).get("passed").asBoolean()).isTrue();
    }

    @Test
    void anExitRestartsOnlyTheExamAndRejectingAnAnswerRequiresPractice() throws Exception {
        long id = createPublished();
        var exam = practice(id);
        String path = ATTEMPTS + exam.get("attemptId") + "/exit";
        var event = Map.of("reason", "Pestaña oculta");
        write(current, path, event, 409);
        write(teacher, group + "/policy", Map.of("enforceExit", true), 204);
        write(current, path, event, 204);
        submit(exam, "Hello", 404);
        var retry = start(id);
        assertThat(retry.get("mode").asText()).isEqualTo("EXAM");
        assertThat(retry.get("attemptId")).isNotEqualTo(exam.get("attemptId"));
        assertThat(read(teacher, group + "/incidents").at("/0/reviewed").asBoolean()).isFalse();
        write(teacher, "/api/teacher/incidents/" + exam.get("attemptId") + "/resolve", null, 204);
        assertThat(read(teacher, group + "/incidents").at("/0/reviewed").asBoolean()).isTrue();
        submit(retry, "Unknown", 200);
        write(teacher, decision(retry), Map.of("accept", false), 204);
        assertThat(read(current, LESSONS).at("/0/status").asText()).isEqualTo("REINFORCEMENT");
        var reinforcement = start(id);
        assertThat(reinforcement.at("/questions/0/type").asText()).isEqualTo("CHOICE");
    }

    @Test
    void sectionsApplyIndividualQuotasAndOnlyTheExitedSectionRepeats() throws Exception {
        var bank = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 6; i++) {
            bank.add(Map.of("prompt", "Saludo " + i, "section", i < 2 ? "Guiada" : "Intensiva",
                    "topic", "Saludos", "answers", List.of("Hello"), "explanation", "Es un saludo."));
        }
        var lesson = new HashMap<String, Object>();
        lesson.put("title", "Dos apartados");
        lesson.put("questions", bank);
        lesson.put("questionsPerAttempt", 3);
        lesson.put("practiceSections", List.of(Map.of("name", "Guiada", "count", 3)));
        write(teacher, group + "/lessons", lesson, 400);
        lesson.put("practiceSections", List.of(Map.of("name", "Guiada", "count", 1),
                Map.of("name", "Intensiva", "count", 2)));
        write(teacher, group + "/lessons", lesson, 204);
        write(teacher, group + "/policy", Map.of("enforceExit", true), 204);
        var lessonInfo = read(current, LESSONS).get(0);
        long id = lessonInfo.get("id").asLong();
        assertThat(lessonInfo.get("sectionName").asText()).isEqualTo("Guiada");
        assertThat(lessonInfo.get("sectionCount").asInt()).isEqualTo(2);
        assertThat(lessonInfo.get("questionCount").asInt()).isEqualTo(1);
        assertThat(read(teacher, EDIT + id + "/draft").at("/practiceSections/1/name").asText()).isEqualTo("Intensiva");
        var first = start(id);
        assertThat(first.get("questions").size()).isEqualTo(1);
        write(current, ATTEMPTS + first.get("attemptId") + "/answer", Map.of(
                "questionId", first.at("/questions/0/id"), "answer", "Hello"), 200);
        var second = start(id);
        assertThat(second.get("sectionIndex").asInt()).isEqualTo(2);
        assertThat(second.get("sectionName").asText()).isEqualTo("Intensiva");
        assertThat(second.get("questions").size()).isEqualTo(2);
        var interrupted = ATTEMPTS + second.get("attemptId");
        write(current, interrupted + "/answer", Map.of(
                "questionId", second.at("/questions/0/id"), "answer", "Hello"), 200);
        assertThat(start(id).get("questions").size()).isEqualTo(1);
        write(current, interrupted + "/exit", Map.of("reason", "Salida"), 204);
        var retry = start(id);
        assertThat(retry.get("questions").size()).isEqualTo(2);
        assertThat(retry.get("sectionIndex").asInt()).isEqualTo(2);
        for (var q : retry.get("questions")) {
            assertThat(second.get("questions")).doesNotContain(q);
            assertThat(q.get("section").asText()).isEqualTo("Intensiva");
            write(current, ATTEMPTS + retry.get("attemptId") + "/answer",
                    Map.of("questionId", q.get("id"), "answer", "Hello"), 200);
        }
        var exam = start(id);
        assertThat(exam.get("mode").asText()).isEqualTo("EXAM");
        assertThat(exam.get("questions").size()).isEqualTo(3);
    }

    @Test
    void twoHundredQuestionsAreAllowedPerBankWithFiftySelectedAtMost() throws Exception {
        var bank = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 201; i++) {
            bank.add(Map.of("prompt", "Ejercicio " + i, "topic", "Saludos",
                    "answers", List.of("Hello"), "explanation", "Es un saludo."));
        }
        var content = new HashMap<String, Object>();
        content.put("title", "Banco extenso");
        content.put("questions", bank);
        content.put("examQuestions", bank);
        write(teacher, group + "/lessons", content, 400);
        bank.removeLast();
        content.put("questionsPerAttempt", 51);
        write(teacher, group + "/lessons", content, 400);
        content.remove("questionsPerAttempt");
        write(teacher, group + "/lessons", content, 204);
        var lesson = read(current, LESSONS).get(0);
        assertThat(lesson.path("bankSize").asInt()).isEqualTo(200);
        long id = lesson.get("id").asLong();
        assertThat(read(teacher, EDIT + id + "/draft").path("examQuestions").size()).isEqualTo(200);
        assertThat(start(id).path("questions").size()).isEqualTo(50);
    }

    @Test
    void internalTagsAreVersionedAndOnlyTheMappedTopicAndSectionBecomeReinforcement() throws Exception {
        var content = new HashMap<>(draft("Prueba de etiquetas"));
        var practice = List.of(
                Map.of("prompt", "Saludo inicial", "topic", "Saludos", "section", "Guiada",
                        "answers", List.of("Hello"), "explanation", "Hello es un saludo."),
                Map.of("prompt", "Saludo informal", "topic", "Saludos", "section", "Integración",
                        "answers", List.of("Hi"), "explanation", "Hi es informal."),
                Map.of("prompt", "Despedida", "topic", "Despedidas", "section", "Intensiva",
                        "answers", List.of("Bye"), "explanation", "Bye es una despedida."));
        var question = new HashMap<String, Object>();
        question.put("prompt", "Saludá a un compañero.");
        question.put("topic", "Saludos");
        question.put("answers", List.of("Hi"));
        question.put("explanation", "Hi es un saludo.");
        question.put("skill", "Producción escrita");
        question.put("objective", "Distinguir registros");
        question.put("errorType", "Registro incorrecto");
        question.put("reinforcementSection", "Intensiva");
        content.put("questions", practice);
        content.put("examQuestions", List.of(question));
        content.put("questionsPerAttempt", 1);
        write(teacher, group + "/lessons", content, 400);
        question.put("reinforcementSection", "Integración");
        write(teacher, group + "/lessons", content, 204);
        long id = read(current, LESSONS).at("/0/id").asLong();
        var source = read(teacher, EDIT + id + "/versions/1").at("/examQuestions/0");
        for (String key : List.of("skill", "objective", "errorType", "reinforcementSection")) {
            assertThat(source.path(key).asText()).isEqualTo(question.get(key));
        }
        var first = start(id);
        write(current, ATTEMPTS + first.get("attemptId") + "/answer",
                Map.of("questionId", first.at("/questions/0/id"), "answer", "Hi"), 200);
        var exam = start(id);
        assertThat(exam.toString()).doesNotContain("skill", "objective", "errorType", "reinforcementSection");
        submit(exam, "Bye", 200);
        var reinforcement = start(id);
        assertThat(reinforcement.get("mode").asText()).isEqualTo("REINFORCEMENT");
        assertThat(reinforcement.at("/questions/0/section").asText()).isEqualTo("Integración");
        assertThat(reinforcement.at("/questions/0/prompt").asText()).isEqualTo("Saludo informal");
    }
}
