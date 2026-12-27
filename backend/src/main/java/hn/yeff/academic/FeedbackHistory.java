package hn.yeff.academic;

import hn.yeff.identity.UserService;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class FeedbackHistory {
    private final JdbcTemplate db;
    private final UserService users;

    FeedbackHistory(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    record Reviewed(long questionId, String prompt, String response, boolean correct,
                    String expected, String explanation) {}

    // Nunca devolver preguntas de un banco completo, examen abierto ni intento anulado.
    @GetMapping("/api/student/attempts/{id}/feedback")
    @Transactional(readOnly = true)
    List<Reviewed> feedback(Principal principal, @PathVariable long id) {
        var rows = new LinkedHashMap<Long, Reviewed>();
        db.query("""
                SELECT q.id, q.prompt, i.response_text, i.is_correct, v.answer_text, q.explanation,
                       e.answer_text, e.explanation, q.case_sensitive, q.punctuation_sensitive, q.space_sensitive
                  FROM learning_attempt a JOIN lesson l ON l.id=a.lesson_id
                  JOIN academy_group g ON g.id=l.group_id AND g.active_block=l.block_no
                  JOIN enrollment n ON n.group_id=g.id AND n.student_id=a.student_id
                  JOIN attempt_item i ON i.attempt_id=a.id JOIN bank_question q ON q.id=i.question_id
                  JOIN accepted_answer v ON v.question_id=q.id AND v.variant_no=1
                  LEFT JOIN common_error e ON e.question_id=q.id
                 WHERE a.id=? AND a.student_id=? AND l.archived=0 AND a.activity='EXAM'
                   AND a.finished_at IS NOT NULL AND a.voided_at IS NULL
                   AND NOT EXISTS (SELECT 1 FROM attempt_item p WHERE p.attempt_id=a.id AND p.pending_review=1)
                 ORDER BY i.item_no, e.error_no
                """, r -> {
            long question = r.getLong(1);
            boolean correct = r.getInt(4) == 1;
            var rules = new Grading.Rules(r.getInt(9)==1, r.getInt(10)==1, r.getInt(11)==1);
            boolean exactError = !correct && r.getString(7) != null &&
                    rules.normalize(r.getString(3)).equals(rules.normalize(r.getString(7)));
            if (exactError || !rows.containsKey(question)) {
                rows.put(question, new Reviewed(question, r.getString(2), r.getString(3), correct,
                        correct ? "" : r.getString(5), r.getString(exactError ? 8 : 6)));
            }
        }, id, users.idOf(principal.getName()));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "La revisión de esta evaluación no está disponible.");
        return List.copyOf(rows.values());
    }
}
