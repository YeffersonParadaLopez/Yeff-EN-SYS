package hn.yeff.academic;

import hn.yeff.identity.UserService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static hn.yeff.academic.AcademicApi.*;
import static hn.yeff.academic.AcademicApi.Stage.*;

@Service
@Transactional(readOnly = true)
class AcademicQueries {
    private final JdbcTemplate db;
    private final UserService users;

    AcademicQueries(JdbcTemplate db, UserService users) {
        this.db = db;
        this.users = users;
    }

    private static final String HISTORY = """
            SELECT a.id, a.student_id, a.lesson_id, a.activity, a.finished_at,
                   COUNT(*) AS item_count, COALESCE(SUM(i.is_correct), 0) AS hits
              FROM learning_attempt a
              JOIN attempt_item i ON i.attempt_id = a.id
              JOIN lesson l ON l.id = a.lesson_id
              JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
            """;
    private static final String HISTORY_GROUP = """
             GROUP BY a.id, a.student_id, a.lesson_id, a.activity, a.finished_at
            """;
    private static final String HISTORY_ORDER = HISTORY_GROUP + " ORDER BY a.id";
    private static final String LESSONS = """
            SELECT l.id, l.title, l.lesson_no, l.batch_size, g.group_name,
                   (SELECT COUNT(*) FROM bank_question q WHERE q.lesson_id = l.id) AS bank_size
              FROM lesson l JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
            """;

    List<Group> groups(String username) {
        record Owned(long id, String name) {}
        var groups = db.query("SELECT id, group_name FROM academy_group WHERE teacher_id = ? ORDER BY id",
                (rs, i) -> new Owned(rs.getLong(1), rs.getString(2)), users.idOf(username));
        return groups.stream().map(g -> dashboard(g.id(), g.name())).toList();
    }

    private Group dashboard(long group, String name) {
        // Dos sesiones pueden abrirse en un orden y entregarse en el inverso.
        var histories = db.query(HISTORY + " WHERE g.id = ? AND a.activity = 'EXAM' AND a.finished_at IS NOT NULL "
                        + HISTORY_GROUP + " ORDER BY a.finished_at, a.id", AcademicQueries::attempt, group).stream()
                .collect(Collectors.groupingBy(Attempt::studentId));
        var students = db.query("""
                SELECT u.id, u.username, u.display_name FROM enrollment e
                  JOIN app_user u ON u.id = e.student_id
                 WHERE e.group_id = ? ORDER BY u.display_name, u.id
                """, (rs, row) -> {
            long student = rs.getLong("id");
            var results = results(histories.getOrDefault(student, List.of()));
            int passed = (int) results.stream().filter(Result::passed).map(Result::lessonId).distinct().count();
            int percent = (int) Math.round(passed * 100.0 / 30);
            return new RosterItem(student, rs.getString("username"), rs.getString("display_name"),
                    passed, percent, results);
        }, group);
        var lessons = db.query(LESSONS + " WHERE g.id = ? ORDER BY l.lesson_no",
                (rs, row) -> new Lesson(rs.getLong("id"), rs.getString("title"), rs.getInt("lesson_no"),
                        rs.getInt("batch_size"), rs.getInt("bank_size")), group);
        var reviews = db.query("""
                SELECT r.id, u.display_name, q.topic, l.id AS lesson_id
                  FROM review_request r
                  JOIN learning_attempt a ON a.id = r.attempt_id
                  JOIN bank_question q ON q.id = r.question_id
                  JOIN app_user u ON u.id = a.student_id
                  JOIN lesson l ON l.id = a.lesson_id
                 WHERE l.group_id = ? AND r.resolved_at IS NULL ORDER BY r.id
                """, (rs, row) -> new Review(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4)), group);
        return new Group(group, name, students, lessons, reviews);
    }

    List<StudentLesson> lessons(String username) {
        long student = users.idOf(username);
        var histories = db.query(HISTORY + " WHERE a.student_id = ? " + HISTORY_ORDER,
                        AcademicQueries::attempt, student).stream()
                .collect(Collectors.groupingBy(Attempt::lessonId));
        return db.query(LESSONS + """
                 JOIN enrollment e ON e.group_id = g.id
                WHERE e.student_id = ? ORDER BY g.id, l.lesson_no
                """, (rs, row) -> {
            long lesson = rs.getLong("id");
            var history = histories.getOrDefault(lesson, List.of());
            return new StudentLesson(lesson, rs.getString("group_name"), rs.getString("title"),
                    rs.getInt("lesson_no"), rs.getInt("batch_size"), rs.getInt("bank_size"),
                    history.isEmpty() ? PRACTICE : history.getLast().stage(), results(history));
        }, student);
    }

    Optional<Attempt> latest(long student, long lesson) {
        return db.query(HISTORY + " WHERE a.student_id = ? AND a.lesson_id = ? " + HISTORY_ORDER
                + " DESC FETCH FIRST 1 ROWS ONLY", AcademicQueries::attempt, student, lesson).stream().findFirst();
    }

    private static List<Result> results(List<Attempt> history) {
        return history.stream().filter(a -> a.activity == EXAM && a.finished)
                .map(a -> new Result(a.lessonId, a.id, a.correct, a.total, Grading.passed(a.correct, a.total))).toList();
    }

    private static Attempt attempt(ResultSet rs, int row) throws SQLException {
        return new Attempt(rs.getLong("id"), rs.getLong("student_id"), rs.getLong("lesson_id"),
                Stage.valueOf(rs.getString("activity")), rs.getObject("finished_at") != null,
                rs.getInt("hits"), rs.getInt("item_count"));
    }

    record Attempt(long id, long studentId, long lessonId, Stage activity, boolean finished, int correct, int total) {
        Stage stage() {
            if (!finished) return activity;
            if (activity == EXAM) return Grading.passed(correct, total) ? PASSED : REINFORCEMENT;
            return EXAM;
        }
    }
}
