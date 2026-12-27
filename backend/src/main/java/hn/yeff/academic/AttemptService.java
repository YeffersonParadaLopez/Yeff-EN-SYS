package hn.yeff.academic;

import hn.yeff.identity.UserService;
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

    AttemptService(JdbcTemplate db, UserService users, AcademicQueries queries) {
        this.db = db;
        this.users = users;
        this.queries = queries;
    }

    Activity start(String username, long lesson) {
        long student = lockStudent(username);
        int count = db.queryForList("""
                SELECT l.batch_size FROM lesson l
                  JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
                  JOIN enrollment e ON e.group_id = g.id
                 WHERE e.student_id = ? AND l.id = ?
                """, Integer.class, student, lesson).stream().findFirst().orElseThrow(AttemptService::missing);
        var last = queries.latest(student, lesson);
        Stage stage = last.map(AcademicQueries.Attempt::stage).orElse(PRACTICE);
        if (stage == PASSED) throw conflict("Ya aprobaste esta sesión.");
        if (last.isPresent() && !last.get().finished()) {
            return activity(last.get().id(), stage);
        }

        var bank = db.query("""
                SELECT q.id, q.topic, q.difficulty,
                       COALESCE((SELECT MAX(a.id) FROM attempt_item i JOIN learning_attempt a ON a.id = i.attempt_id
                                  WHERE i.question_id = q.id AND a.student_id = ? AND a.lesson_id = q.lesson_id), 0)
                  FROM bank_question q WHERE q.lesson_id = ?
                """, (rs, row) -> new ExerciseSelector.Candidate(rs.getLong(1), rs.getString(2),
                        rs.getInt(3), rs.getLong(4)), student, lesson);
        Map<String, Integer> quotas = new HashMap<>();
        if (stage == REINFORCEMENT) {
            db.query("""
                    SELECT q.topic, COUNT(*) FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                     WHERE i.attempt_id = ? AND i.is_correct = 0 GROUP BY q.topic
                    """, rs -> { quotas.put(rs.getString(1), rs.getInt(2)); }, last.orElseThrow().id());
        }
        Set<Long> previousExam = Set.of();
        if (stage == EXAM && last.orElseThrow().activity() == REINFORCEMENT) {
            previousExam = Set.copyOf(db.queryForList("""
                    SELECT question_id FROM attempt_item WHERE attempt_id = (
                        SELECT MAX(id) FROM learning_attempt
                         WHERE student_id = ? AND lesson_id = ? AND activity = 'EXAM')
                    """, Long.class, student, lesson));
        }
        var chosen = ExerciseSelector.choose(bank, count, quotas, previousExam);
        long id = db.queryForObject("SELECT academic_id.NEXTVAL FROM dual", Long.class);
        db.update("INSERT INTO learning_attempt(id, student_id, lesson_id, activity) VALUES(?, ?, ?, ?)",
                id, student, lesson, stage.name());
        int position = 0;
        for (long question : chosen) {
            db.update("INSERT INTO attempt_item(attempt_id, item_no, question_id) VALUES(?, ?, ?)",
                    id, ++position, question);
        }
        return activity(id, stage);
    }

    private Activity activity(long id, Stage stage) {
        var questions = db.query("""
                SELECT q.id, q.prompt FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                 WHERE i.attempt_id = ? AND i.response_text IS NULL ORDER BY i.item_no
                """, (rs, row) -> new Question(rs.getLong(1), rs.getString(2)), id);
        return new Activity(id, stage, questions);
    }

    Correction answer(String username, long id, Answer response) {
        OwnedAttempt attempt = owned(username, id);
        if (attempt.activity == EXAM) throw conflict("Entregá todas las respuestas juntas al terminar la evaluación.");
        Item item = items(id).get(response.questionId());
        if (item == null) throw missing();
        Feedback feedback = check(id, item, response.answer());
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
        var feedback = items.values().stream().map(q -> check(id, q, answers.get(q.id))).toList();
        int hits = (int) feedback.stream().filter(Feedback::correct).count();
        if (!attempt.finished) finish(id);
        return new Grade(attempt.lesson, id, hits, items.size(), Grading.passed(hits, items.size()), feedback);
    }

    private Feedback check(long attempt, Item item, String answer) {
        boolean correct;
        if (item.response != null) {
            if (!item.response.equals(answer)) throw conflict("Esta respuesta ya quedó registrada.");
            correct = item.correct;
        } else {
            correct = Grading.matches(answer, item.variants);
            db.update("""
                    UPDATE attempt_item SET response_text = ?, is_correct = ?
                     WHERE attempt_id = ? AND question_id = ?
                    """, answer, correct ? 1 : 0, attempt, item.id);
        }
        return new Feedback(item.id, correct, item.variants.getFirst(), item.explanation);
    }

    private void finish(long id) {
        db.update("UPDATE learning_attempt SET finished_at = CURRENT_TIMESTAMP WHERE id = ?", id);
    }

    private record Item(long id, String explanation, String response, boolean correct, List<String> variants) {}

    private Map<Long, Item> items(long attempt) {
        var items = new LinkedHashMap<Long, Item>();
        db.query("""
                SELECT q.id, q.explanation, i.response_text, i.is_correct, v.answer_text
                  FROM attempt_item i JOIN bank_question q ON q.id = i.question_id
                  JOIN accepted_answer v ON v.question_id = q.id
                 WHERE i.attempt_id = ? ORDER BY i.item_no, v.variant_no
                """, rs -> {
            long id = rs.getLong(1);
            if (!items.containsKey(id)) {
                items.put(id, new Item(id, rs.getString(2), rs.getString(3), rs.getInt(4) == 1, new ArrayList<>()));
            }
            items.get(id).variants.add(rs.getString(5));
        }, attempt);
        return items;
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

    private record OwnedAttempt(long student, long lesson, Stage activity, boolean finished) {}

    private OwnedAttempt owned(String username, long id) {
        long student = lockStudent(username);
        return db.query("""
                SELECT a.lesson_id, a.activity, a.finished_at FROM learning_attempt a
                  JOIN lesson l ON l.id = a.lesson_id
                  JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
                  JOIN enrollment e ON e.group_id = g.id AND e.student_id = a.student_id
                 WHERE a.id = ? AND a.student_id = ?
                """, (rs, row) -> new OwnedAttempt(student, rs.getLong(1),
                Stage.valueOf(rs.getString(2)), rs.getObject(3) != null), id, student)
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
