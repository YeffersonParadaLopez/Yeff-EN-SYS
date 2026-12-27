package hn.yeff.academic;

import hn.yeff.identity.UserService;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
class ReviewService {
    private final JdbcTemplate db;
    private final UserService users;
    private final Publications publications;

    ReviewService(JdbcTemplate db, UserService users, Publications publications) {
        this.db = db;
        this.users = users;
        this.publications = publications;
    }

    List<Pending> pending(String teacher, long group) {
        return db.query("""
                SELECT a.id, i.question_id, u.display_name, r.title, q.prompt, i.response_text, v.answer_text
                  FROM attempt_item i JOIN learning_attempt a ON a.id = i.attempt_id
                  JOIN bank_question q ON q.id = i.question_id
                  JOIN accepted_answer v ON v.question_id = q.id AND v.variant_no = 1
                  JOIN lesson l ON l.id = a.lesson_id
                  JOIN lesson_release r ON r.lesson_id = l.id AND r.version_no = a.lesson_version
                  JOIN app_user u ON u.id = a.student_id
                  JOIN academy_group g ON g.id = l.group_id
                 WHERE g.id = ? AND g.teacher_id = ? AND i.pending_review = 1
                   AND a.finished_at IS NOT NULL AND a.voided_at IS NULL ORDER BY a.finished_at, a.id, i.item_no
                """, (rs, row) -> new Pending(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7)), group, users.idOf(teacher));
    }

    void decide(String teacher, long attempt, long question, Decision decision) {
        if (!decision.accept() && decision.addVariant()) {
            throw new ResponseStatusException(BAD_REQUEST, "Solo una respuesta aceptada puede incorporarse al banco.");
        }
        long owner = users.idOf(teacher);
        record Subject(long student, long lesson, int version) {}
        var subject = db.query("""
                SELECT a.student_id, l.id, a.lesson_version
                  FROM learning_attempt a JOIN lesson l ON l.id = a.lesson_id
                  JOIN academy_group g ON g.id = l.group_id
                 WHERE a.id = ? AND g.teacher_id = ? AND a.voided_at IS NULL AND a.finished_at IS NOT NULL
                """, (rs, row) -> new Subject(rs.getLong(1), rs.getLong(2), rs.getInt(3)), attempt, owner)
                .stream().findFirst().orElseThrow(ReviewService::missing);
        db.queryForObject("SELECT id FROM app_user WHERE id = ? FOR UPDATE", Long.class, subject.student());
        var answer = db.queryForList("""
                SELECT response_text FROM attempt_item WHERE attempt_id = ? AND question_id = ? AND pending_review = 1
                """, String.class, attempt, question).stream().findFirst().orElseThrow(ReviewService::missing);
        if (decision.addVariant()) publications.acceptVariant(subject.lesson(), subject.version(), question, answer);
        db.update("UPDATE attempt_item SET is_correct = ?, pending_review = 0 WHERE attempt_id = ? AND question_id = ?",
                decision.accept() ? 1 : 0, attempt, question);
        db.update("""
                INSERT INTO answer_decision(attempt_id, question_id, teacher_id, accepted, promoted)
                VALUES(?, ?, ?, ?, ?)
                """, attempt, question, owner, decision.accept() ? 1 : 0, decision.addVariant() ? 1 : 0);
    }

    List<Incident> incidents(String teacher, long group) {
        return db.query("""
                SELECT a.id, u.display_name, r.title, i.reason, i.occurred_at, i.reviewed_at
                  FROM activity_incident i JOIN learning_attempt a ON a.id = i.attempt_id
                  JOIN lesson l ON l.id = a.lesson_id
                  JOIN lesson_release r ON r.lesson_id = l.id AND r.version_no = a.lesson_version
                  JOIN app_user u ON u.id = a.student_id JOIN academy_group g ON g.id = l.group_id
                 WHERE g.id = ? AND g.teacher_id = ? ORDER BY i.occurred_at DESC, a.id DESC
                """, (rs, row) -> new Incident(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getObject(5, OffsetDateTime.class).toString(), rs.getObject(6) != null), group, users.idOf(teacher));
    }

    void resolve(String teacher, long attempt) {
        long owner = users.idOf(teacher);
        int changed = db.update("""
                UPDATE activity_incident SET reviewed_at = COALESCE(reviewed_at, CURRENT_TIMESTAMP), reviewed_by = ?
                 WHERE attempt_id = ? AND attempt_id IN (
                    SELECT a.id FROM learning_attempt a JOIN lesson l ON l.id = a.lesson_id
                    JOIN academy_group g ON g.id = l.group_id WHERE g.teacher_id = ?)
                """, owner, attempt, owner);
        if (changed == 0) throw missing();
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(NOT_FOUND, "Revisión no disponible.");
    }
}
