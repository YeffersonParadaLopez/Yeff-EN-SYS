package hn.yeff.academic;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.*;

/** Los borradores aceptan cambios. Cada publicación genera filas nuevas e inmutables. */
@Repository
class Publications {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    Publications(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    private String encode(Object data) {
        try {
            return json.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo codificar el contenido.", e);
        }
    }

    private <T> T decode(String text, Class<T> type) {
        try {
            return json.readValue(text, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Contenido guardado incompatible.", e);
        }
    }

    Minutes minutes(String text) {
        return decode(text, Minutes.class);
    }

    List<PracticeSection> sections(String text) {
        if (text == null) return List.of();
        return Arrays.asList(decode(text, PracticeSection[].class));
    }

    List<String> options(String text) {
        if (text == null) return List.of();
        try {
            return json.readValue(text, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Opciones guardadas incompatibles.", e);
        }
    }

    void saveDraft(long lesson, NewLesson draft) {
        db.update("DELETE FROM lesson_draft WHERE lesson_id = ?", lesson);
        db.update("INSERT INTO lesson_draft(lesson_id, content_json) VALUES(?, ?)", lesson, encode(draft));
    }

    Optional<NewLesson> draft(long lesson) {
        return db.query("SELECT content_json FROM lesson_draft WHERE lesson_id = ?",
                (rs, row) -> decode(rs.getString(1), NewLesson.class), lesson).stream().findFirst();
    }

    void publish(long lesson, int version, NewLesson content) {
        int separate = content.examQuestions().isEmpty() ? 0 : 1;
        db.update("""
                INSERT INTO lesson_release(lesson_id, version_no, title, practice_size, exam_size,
                    separate_exam, instructions, minutes_json, practice_sections_json)
                VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, lesson, version, content.title().strip(), content.questionsPerAttempt(),
                content.examQuestionsPerAttempt(), separate, content.instructions(), encode(content.minutes()),
                encode(content.practiceSections()));
        saveBank(lesson, version, "PRACTICE", content.questions());
        saveBank(lesson, version, "EXAM", content.examQuestions());
        db.update("UPDATE lesson SET title = ?, batch_size = ?, current_version = ? WHERE id = ?",
                content.title().strip(), content.questionsPerAttempt(), version, lesson);
    }

    void validate(NewLesson draft) {
        var practices = draft.questions();
        var exams = draft.examQuestions().isEmpty() ? practices : draft.examQuestions();
        if (draft.questionsPerAttempt() > practices.size() || draft.examQuestionsPerAttempt() > exams.size()) {
            throw invalid("El banco no tiene suficientes preguntas por intento.");
        }
        var topics = new HashSet<String>();
        validateBank(practices, topics, true);
        validateBank(draft.examQuestions(), topics, false);
        validateTargets(practices, practices);
        validateTargets(draft.examQuestions(), practices);
        if (!draft.practiceSections().isEmpty()) validateSections(draft);
        var m = draft.minutes();
        if (m.video() + m.guided() + m.intensive() + m.integration() + m.exam() == 0) {
            throw invalid("Indicá al menos un minuto de trabajo.");
        }
    }

    private void validateTargets(List<NewQuestion> questions, List<NewQuestion> practice) {
        for (var question : questions) {
            String target = question.reinforcementSection().strip();
            if (!target.isEmpty() && practice.stream().noneMatch(p ->
                    p.section().strip().equals(target) && p.topic().strip().equals(question.topic().strip()))) {
                throw invalid("Incluí una pregunta de práctica del tema «" + question.topic().strip()
                        + "» en el apartado de refuerzo «" + target + "».");
            }
        }
    }

    private void validateSections(NewLesson draft) {
        var names = new HashSet<String>();
        int total = 0;
        for (var section : draft.practiceSections()) {
            if (!names.add(section.name())) throw invalid("Cada apartado debe tener un nombre único.");
            long available = draft.questions().stream().filter(q -> q.section().strip().equals(section.name())).count();
            if (section.count() > available) {
                throw invalid("Faltan preguntas de práctica en el apartado «" + section.name() + "».");
            }
            total += section.count();
        }
        if (draft.questions().stream().anyMatch(q -> !names.contains(q.section().strip()))) {
            throw invalid("Asigná cada pregunta de práctica a un apartado configurado.");
        }
        if (total != draft.questionsPerAttempt()) {
            throw invalid("La suma de las cantidades por apartado debe coincidir con la cantidad de práctica.");
        }
    }

    private void validateBank(List<NewQuestion> questions, Set<String> topics, boolean practice) {
        Set<String> prompts = new HashSet<>();
        for (var q : questions) {
            if (q.prompt().isBlank() || q.topic().isBlank() || q.explanation().isBlank() || q.answers().isEmpty()) {
                throw invalid("Completá cada consigna, tema, explicación y respuesta antes de publicar.");
            }
            if (!prompts.add(Grading.normalize(q.prompt()))) {
                throw invalid("Revisá las consignas repetidas dentro de un banco.");
            }
            if (practice) topics.add(q.topic().strip());
            else if (!topics.contains(q.topic().strip())) {
                throw invalid("Incluí en la práctica todos los temas del examen para permitir el refuerzo.");
            }
            var rules = new Grading.Rules(q.caseSensitive(), q.punctuationSensitive(), q.spaceSensitive());
            if (q.answers().stream().map(rules::normalize).anyMatch(String::isBlank)) {
                throw invalid("Revisá las respuestas vacías según la regla de corrección.");
            }
            if (q.type().equals("CHOICE") || q.type().equals("TRUE_FALSE")) {
                int count = new HashSet<>(q.options()).size();
                if (count < 2 || (q.type().equals("TRUE_FALSE") && count != 2)
                        || q.options().stream().noneMatch(o -> rules.matches(o, q.answers()))) {
                    throw invalid("Revisá las opciones y asegurate de incluir una respuesta válida.");
                }
            }
            if (q.commonErrors().stream().anyMatch(error -> rules.matches(error.answer(), q.answers()))) {
                throw invalid("Una respuesta válida no puede figurar como error frecuente.");
            }
        }
    }

    private void saveBank(long lesson, int version, String purpose, List<NewQuestion> questions) {
        for (NewQuestion question : questions) {
            long id = db.queryForObject("SELECT academic_id.NEXTVAL FROM dual", Long.class);
            db.update("""
                    INSERT INTO bank_question(id, lesson_id, prompt, topic, explanation, difficulty, version_no,
                        purpose, question_type, section_title, options_json,
                        case_sensitive, punctuation_sensitive, space_sensitive,
                        skill, objective, error_type, reinforcement_section)
                    VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, id, lesson, question.prompt().strip(), question.topic().strip(), question.explanation().strip(),
                    question.difficulty(), version, purpose, question.type(), question.section().strip(),
                    encode(question.options()), question.caseSensitive() ? 1 : 0,
                    question.punctuationSensitive() ? 1 : 0, question.spaceSensitive() ? 1 : 0,
                    question.skill().strip(), question.objective().strip(), question.errorType().strip(),
                    question.reinforcementSection().strip());
            int variant = 0;
            for (String answer : question.answers()) {
                db.update("INSERT INTO accepted_answer(question_id, variant_no, answer_text) VALUES(?, ?, ?)",
                        id, ++variant, answer);
            }
            int errorNo = 0;
            for (var error : question.commonErrors()) {
                db.update("""
                        INSERT INTO common_error(question_id, error_no, answer_text, explanation)
                        VALUES(?, ?, ?, ?)
                        """, id, ++errorNo, error.answer(), error.explanation());
            }
        }
    }

    NewLesson load(long lesson, int version) {
        var metadata = db.query("""
                SELECT title, practice_size, exam_size, instructions, minutes_json, practice_sections_json
                  FROM lesson_release WHERE lesson_id = ? AND version_no = ?
                """, (rs, row) -> new NewLesson(rs.getString(1), List.of(), rs.getInt(2), rs.getString(4),
                        minutes(rs.getString(5)), List.of(), rs.getInt(3), sections(rs.getString(6))), lesson, version)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Versión no encontrada."));
        var answers = new HashMap<Long, List<String>>();
        var errors = new HashMap<Long, List<CommonError>>();
        db.query("""
                SELECT v.question_id, v.answer_text FROM accepted_answer v JOIN bank_question q ON q.id = v.question_id
                WHERE q.lesson_id = ? AND q.version_no = ? ORDER BY v.question_id, v.variant_no
                """, rs -> {
            answers.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>()).add(rs.getString(2));
        }, lesson, version);
        db.query("""
                SELECT e.question_id, e.answer_text, e.explanation FROM common_error e
                  JOIN bank_question q ON q.id = e.question_id
                WHERE q.lesson_id = ? AND q.version_no = ? ORDER BY e.question_id, e.error_no
                """, rs -> {
            errors.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>())
                    .add(new CommonError(rs.getString(2), rs.getString(3)));
        }, lesson, version);
        var practice = new ArrayList<NewQuestion>();
        var exam = new ArrayList<NewQuestion>();
        db.query("""
                SELECT id, purpose, prompt, topic, explanation, difficulty, question_type,
                       options_json, section_title, case_sensitive, punctuation_sensitive, space_sensitive,
                       skill, objective, error_type, reinforcement_section
                  FROM bank_question WHERE lesson_id = ? AND version_no = ? ORDER BY id
                """, rs -> {
            long id = rs.getLong("id");
            var target = rs.getString("purpose").equals("EXAM") ? exam : practice;
            target.add(new NewQuestion(rs.getString("prompt"), rs.getString("topic"), answers.get(id),
                    rs.getString("explanation"), rs.getInt("difficulty"), rs.getString("question_type"),
                    options(rs.getString("options_json")), rs.getString("section_title"),
                    rs.getInt("case_sensitive") == 1, rs.getInt("punctuation_sensitive") == 1,
                    rs.getInt("space_sensitive") == 1, errors.get(id),
                    rs.getString("skill"), rs.getString("objective"), rs.getString("error_type"),
                    rs.getString("reinforcement_section")));
        }, lesson, version);
        return new NewLesson(metadata.title(), practice, metadata.questionsPerAttempt(), metadata.instructions(),
                metadata.minutes(), exam, metadata.examQuestionsPerAttempt(), metadata.practiceSections());
    }

    /** Agregar una variante no modifica la publicación con la que se calificó al alumno. */
    void acceptVariant(long lesson, int version, long question, String answer) {
        int current = db.queryForObject("SELECT current_version FROM lesson WHERE id = ? FOR UPDATE", Integer.class, lesson);
        if (version != current || draft(lesson).isPresent()) {
            throw new ResponseStatusException(CONFLICT,
                    "La sesión tiene cambios. Aceptá solo esta respuesta y editá el banco actual por separado.");
        }
        var previous = load(lesson, version);
        var source = db.queryForMap("SELECT purpose, prompt FROM bank_question WHERE id = ?", question);
        var bank = "EXAM".equals(source.get("purpose")) ? previous.examQuestions() : previous.questions();
        for (int i = 0; i < bank.size(); i++) {
            var q = bank.get(i);
            if (!q.prompt().equals(source.get("prompt"))) continue;
            if (q.answers().size() >= 12) throw invalid("Ya hay 12 variantes. Aceptá solo esta respuesta.");
            var variants = new ArrayList<>(q.answers());
            variants.add(answer);
            bank.set(i, q.withAnswers(variants));
            validate(previous);
            publish(lesson, current + 1, previous);
            return;
        }
        throw invalid("No se localizó la pregunta.");
    }

    private ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(BAD_REQUEST, reason);
    }
}
