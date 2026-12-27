package hn.yeff.academic;

import hn.yeff.identity.UserService;
import hn.yeff.media.MediaGate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static hn.yeff.academic.AcademicApi.*;
import static hn.yeff.academic.AcademicApi.Stage.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
class AttemptService {
    private final JdbcTemplate db;
    private final UserService users;
    private final AcademicQueries queries;
    private final Publications publications;
    private final MediaGate media;

    AttemptService(JdbcTemplate db, UserService users, AcademicQueries queries,
                   Publications publications, MediaGate media) {
        this.publications = publications;
        this.media = media;
        this.db = db;
        this.users = users;
        this.queries = queries;
    }

    Activity start(String username, long lesson) {
        long student = lockStudent(username);
        record Visible(int version, boolean enforce) {}
        var available = db.query("""
                SELECT l.current_version, g.enforce_exit FROM lesson l
                  JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
                  JOIN enrollment e ON e.group_id = g.id
                 WHERE e.student_id = ? AND l.id = ? AND l.archived = 0 AND l.current_version > 0
                """, (rs, row) -> new Visible(rs.getInt(1), rs.getInt(2) == 1), student, lesson)
                .stream().findFirst().orElseThrow(AttemptService::missing);
        media.requireWatched(student, lesson);
        var last = queries.latest(student, lesson);
        Stage stage = last.map(AcademicQueries.Attempt::stage).orElse(PRACTICE);
        if (stage == PASSED) throw conflict("Ya aprobaste esta sesión.");
        if (stage == REVIEW_PENDING) throw conflict("Tu profesor todavía está revisando la evaluación.");

        // Hasta terminar el recorrido, la evaluación y los refuerzos usan la versión de la práctica.
        int version = last.map(AcademicQueries.Attempt::version).orElse(available.version());
        record Settings(int practiceSize, int examSize, boolean separate, List<PracticeSection> sections) {}
        var settings = db.queryForObject("""
                SELECT practice_size, exam_size, separate_exam, practice_sections_json FROM lesson_release
                 WHERE lesson_id = ? AND version_no = ?
                """, (rs, row) -> new Settings(rs.getInt(1), rs.getInt(2), rs.getInt(3) == 1,
                publications.sections(rs.getString(4))), lesson, version);
        var step = AcademicQueries.step(last, stage, settings.sections(), settings.practiceSize(), settings.examSize());
        if (last.isPresent() && !last.get().finished()) {
            return activity(last.get().id(), stage, available.enforce(), step);
        }
        String purpose = stage == EXAM && settings.separate() ? "EXAM" : "PRACTICE";
        var bank = db.query("""
                SELECT q.id, q.topic, q.difficulty,
                       COALESCE((SELECT MAX(a.id) FROM attempt_item i JOIN learning_attempt a ON a.id = i.attempt_id
                                  WHERE i.question_id = q.id AND a.student_id = ? AND a.lesson_id = q.lesson_id), 0), q.section_title
                  FROM bank_question q WHERE q.lesson_id = ? AND q.version_no = ? AND q.purpose = ?
                    AND (? = 0 OR q.section_title = ?)
                """, (rs, row) -> new ExerciseSelector.Candidate(rs.getLong(1), rs.getString(2),
                        rs.getInt(3), rs.getLong(4), Objects.toString(rs.getString(5), "")),
                student, lesson, version, purpose, step.name().isEmpty() ? 0 : 1, step.name());
        List<ExerciseSelector.Target> targets = List.of();
        if (stage == REINFORCEMENT) {
            targets = db.query("""
                    SELECT q.topic, q.reinforcement_section, COUNT(*)
                      FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                     WHERE i.attempt_id = ? AND i.is_correct = 0
                     GROUP BY q.topic, q.reinforcement_section
                    """, (rs, row) -> new ExerciseSelector.Target(rs.getString(1),
                    Objects.toString(rs.getString(2), ""), rs.getInt(3)), last.orElseThrow().id());
        }
        Set<Long> previousExam = Set.of();
        if (stage == EXAM && last.orElseThrow().activity() == REINFORCEMENT) {
            previousExam = Set.copyOf(db.queryForList("""
                    SELECT question_id FROM attempt_item WHERE attempt_id = (
                        SELECT MAX(id) FROM learning_attempt
                         WHERE student_id = ? AND lesson_id = ? AND activity = 'EXAM')
                    """, Long.class, student, lesson));
        }
        var chosen = stage == REINFORCEMENT ? ExerciseSelector.reinforce(bank, targets)
                : ExerciseSelector.choose(bank, step.count(), previousExam);
        long id = db.queryForObject("SELECT academic_id.NEXTVAL FROM dual", Long.class);
        db.update("""
                INSERT INTO learning_attempt(id, student_id, lesson_id, activity, lesson_version, practice_step, practice_total)
                VALUES(?, ?, ?, ?, ?, ?, ?)
                """, id, student, lesson, stage.name(), version, step.index(), step.total());
        int position = 0;
        for (long question : chosen) {
            db.update("INSERT INTO attempt_item(attempt_id, item_no, question_id) VALUES(?, ?, ?)",
                    id, ++position, question);
        }
        return activity(id, stage, available.enforce(), step);
    }

    private Activity activity(long id, Stage stage, boolean enforce, AcademicQueries.Step step) {
        var questions = db.query("""
                SELECT q.id, q.prompt, q.question_type, q.options_json, q.section_title
                  FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                 WHERE i.attempt_id = ? AND i.response_text IS NULL ORDER BY i.item_no
                """, (rs, row) -> new Question(rs.getLong(1), rs.getString(2), rs.getString(3),
                publications.options(rs.getString(4)), Objects.toString(rs.getString(5), "")), id);
        return new Activity(id, stage, questions, enforce, step.name(), step.index(), step.total());
    }

    Correction answer(String username, long id, Answer response) {
        OwnedAttempt attempt = owned(username, id);
        if (attempt.activity == EXAM) throw conflict("Entregá todas las respuestas juntas al terminar la evaluación.");
        Item item = items(id).get(response.questionId());
        if (item == null) throw missing();
        Feedback feedback = check(id, item, response.answer(), false);
        boolean finished = attempt.finished || db.queryForObject("""
                SELECT COUNT(*) FROM attempt_item WHERE attempt_id = ? AND response_text IS NULL
                """, Integer.class, id) == 0;
        if (!attempt.finished && finished) finish(id);
        return new Correction(feedback.correct(), feedback.expected(), feedback.explanation(), finished);
    }

    Grade submit(String username, long id, Submission submission) {
        OwnedAttempt attempt = owned(username, id);
        if (attempt.activity != EXAM) throw conflict("Completá la práctica antes de la evaluación.");
        var items = items(id);
        Map<Long, String> answers = new HashMap<>();
        for (Answer answer : submission.answers()) {
            if (answers.put(answer.questionId(), answer.answer()) != null) {
                throw new ResponseStatusException(BAD_REQUEST, "Hay respuestas duplicadas.");
            }
        }
        if (!answers.keySet().equals(items.keySet())) {
            throw new ResponseStatusException(BAD_REQUEST, "Respondé cada pregunta de este intento una sola vez.");
        }
        var feedback = items.values().stream().map(q -> check(id, q, answers.get(q.id), true)).toList();
        int hits = (int) feedback.stream().filter(Feedback::correct).count();
        if (!attempt.finished) finish(id);
        boolean pending = feedback.stream().anyMatch(Feedback::pending);
        return new Grade(attempt.lesson, id, hits, items.size(), !pending && Grading.passed(hits, items.size()),
                feedback, pending);
    }

    private Feedback check(long attempt, Item item, String answer, boolean exam) {
        var known = item.errors.stream().filter(error ->
                item.rules.normalize(error.answer()).equals(item.rules.normalize(answer))).findFirst();
        boolean correct;
        boolean pending;
        if (item.response != null) {
            if (!item.response.equals(answer)) throw conflict("Esta respuesta ya quedó registrada.");
            correct = item.correct;
            pending = item.pending;
        } else {
            correct = item.rules.matches(answer, item.variants);
            pending = !correct && exam && item.open && known.isEmpty();
            db.update("""
                    UPDATE attempt_item SET response_text = ?, is_correct = ?, pending_review = ?
                     WHERE attempt_id = ? AND question_id = ?
                    """, answer, correct ? 1 : 0, pending ? 1 : 0, attempt, item.id);
        }
        if (pending) return new Feedback(item.id, false, "", "Pendiente de revisión docente.", true);
        String explanation = correct ? item.explanation : known.map(CommonError::explanation).orElse(item.explanation);
        return new Feedback(item.id, correct, item.variants.getFirst(), explanation, false);
    }

    private void finish(long id) {
        db.update("UPDATE learning_attempt SET finished_at = CURRENT_TIMESTAMP WHERE id = ?", id);
    }

    private record Item(long id, String explanation, String response, boolean correct, List<String> variants,
                        boolean pending, boolean open, Grading.Rules rules, List<CommonError> errors) {}

    private Map<Long, Item> items(long attempt) {
        var items = new LinkedHashMap<Long, Item>();
        db.query("""
                SELECT q.id, q.explanation, i.response_text, i.is_correct, v.answer_text, i.pending_review,
                       q.question_type, q.case_sensitive, q.punctuation_sensitive, q.space_sensitive
                  FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                  JOIN accepted_answer v ON v.question_id = q.id
                 WHERE i.attempt_id = ? ORDER BY i.item_no, v.variant_no
                """, rs -> {
            long id = rs.getLong(1);
            if (!items.containsKey(id)) {
                items.put(id, new Item(id, rs.getString(2), rs.getString(3), rs.getInt(4) == 1, new ArrayList<>(),
                        rs.getInt(6) == 1, "OPEN".equals(rs.getString(7)), new Grading.Rules(
                        rs.getInt(8) == 1, rs.getInt(9) == 1, rs.getInt(10) == 1), new ArrayList<>()));
            }
            items.get(id).variants.add(rs.getString(5));
        }, attempt);
        db.query("""
                SELECT e.question_id, e.answer_text, e.explanation FROM common_error e
                  JOIN attempt_item i ON i.question_id = e.question_id WHERE i.attempt_id = ? ORDER BY e.error_no
                """, rs -> {
            items.get(rs.getLong(1)).errors.add(new CommonError(rs.getString(2), rs.getString(3)));
        }, attempt);
        return items;
    }

    void exit(String username, long attempt, Exit event) {
        var owner = owned(username, attempt);
        if (owner.finished || !owner.enforce) throw conflict("Este intento no se puede invalidar.");
        db.update("UPDATE learning_attempt SET voided_at = CURRENT_TIMESTAMP WHERE id = ?", attempt);
        db.update("INSERT INTO activity_incident(attempt_id, reason) VALUES(?, ?)", attempt, event.reason().strip());
    }

    void requestReview(String username, long attempt, long question) {
        OwnedAttempt owner = owned(username, attempt);
        String topic = db.queryForList("""
                SELECT q.topic FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                 WHERE i.attempt_id = ? AND q.id = ?
                """, String.class, attempt, question).stream().findFirst().orElseThrow(AttemptService::missing);
        int pending = db.queryForObject("""
                SELECT COUNT(*) FROM review_request r JOIN learning_attempt a ON a.id = r.attempt_id
                  JOIN bank_question q ON q.id = r.question_id
                  JOIN lesson l ON l.id = a.lesson_id
                 WHERE r.resolved_at IS NULL AND a.student_id = ? AND LOWER(q.topic) = LOWER(?)
                   AND l.group_id = (SELECT group_id FROM lesson WHERE id = ?)
                """, Integer.class, owner.student, topic, owner.lesson);
        if (pending == 0) {
            db.update("INSERT INTO review_request(id, attempt_id, question_id) VALUES(academic_id.NEXTVAL, ?, ?)",
                    attempt, question);
        }
    }

    private record OwnedAttempt(long student, long lesson, Stage activity, boolean finished, boolean enforce) {}

    private OwnedAttempt owned(String username, long id) {
        long student = lockStudent(username);
        return db.query("""
                SELECT a.lesson_id, a.activity, a.finished_at, g.enforce_exit FROM learning_attempt a
                  JOIN lesson l ON l.id = a.lesson_id
                  JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
                  JOIN enrollment e ON e.group_id = g.id AND e.student_id = a.student_id
                 WHERE a.id = ? AND a.student_id = ? AND a.voided_at IS NULL AND l.archived = 0 AND l.current_version > 0
                """, (rs, row) -> new OwnedAttempt(student, rs.getLong(1),
                Stage.valueOf(rs.getString(2)), rs.getObject(3) != null, rs.getInt(4) == 1), id, student)
                .stream().findFirst().orElseThrow(AttemptService::missing);
    }

    // Una sola transacción por alumno. Dos pestañas recuperan el mismo intento y la misma nota.
    private long lockStudent(String username) {
        return db.queryForObject("SELECT id FROM app_user WHERE id = ? FOR UPDATE", Long.class, users.idOf(username));
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Actividad no encontrada.");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(CONFLICT, message);
    }
}
