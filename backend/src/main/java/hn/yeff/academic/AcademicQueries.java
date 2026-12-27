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
    private final Publications publications;

    AcademicQueries(JdbcTemplate db, UserService users, Publications publications) {
        this.db = db;
        this.users = users;
        this.publications = publications;
    }

    private static final String HISTORY = """
            SELECT a.id, a.student_id, a.lesson_id, a.activity, a.finished_at, a.lesson_version, a.practice_step, a.practice_total,
                   COUNT(*) AS item_count, COALESCE(SUM(i.is_correct), 0) AS hits,
                   SUM(i.pending_review) AS waiting_count
              FROM learning_attempt a
              JOIN attempt_item i ON i.attempt_id = a.id AND a.voided_at IS NULL
              JOIN lesson l ON l.id = a.lesson_id
              JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
            """;
    private static final String HISTORY_GROUP = """
             GROUP BY a.id, a.student_id, a.lesson_id, a.activity, a.finished_at, a.lesson_version, a.practice_step, a.practice_total
            """;
    private static final String HISTORY_ORDER = HISTORY_GROUP + " ORDER BY a.id";
    private static final String LESSONS = """
            SELECT l.id, r.title, l.display_order, r.practice_size, g.group_name, g.id AS group_id,
                   l.block_no, g.enforce_exit, r.instructions, r.minutes_json, r.version_no, r.practice_sections_json, r.exam_size,
                   (SELECT COUNT(*) FROM bank_question q WHERE q.lesson_id = l.id
                       AND q.version_no = r.version_no AND q.purpose = 'PRACTICE') AS bank_size
              FROM lesson l JOIN academy_group g ON g.id = l.group_id AND g.active_block = l.block_no
               AND l.archived = 0 AND l.current_version > 0
              JOIN lesson_release r ON r.lesson_id = l.id
            """;

    List<Group> groups(String username) {
        record Owned(long id, String name, int active, boolean enforce) {}
        var groups = db.query("""
                SELECT id, group_name, active_block, enforce_exit FROM academy_group WHERE teacher_id = ? ORDER BY id
                """, (rs, i) -> new Owned(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4) == 1), users.idOf(username));
        return groups.stream().map(g -> dashboard(g.id(), g.name(), g.active(), g.enforce())).toList();
    }

    private Group dashboard(long group, String name, int active, boolean enforce) {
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
        var lessons = db.query(LESSONS + " WHERE g.id = ? AND r.version_no = l.current_version ORDER BY l.display_order",
                (rs, row) -> new Lesson(rs.getLong("id"), rs.getString("title"), rs.getInt("display_order"),
                        rs.getInt("practice_size"), rs.getInt("bank_size")), group);
        var reviews = db.query("""
                SELECT r.id, u.display_name, q.topic, l.id AS lesson_id
                  FROM review_request r
                  JOIN learning_attempt a ON a.id = r.attempt_id
                  JOIN bank_question q ON q.id = r.question_id
                  JOIN app_user u ON u.id = a.student_id
                  JOIN lesson l ON l.id = a.lesson_id
                 WHERE l.group_id = ? AND r.resolved_at IS NULL ORDER BY r.id
                """, (rs, row) -> new Review(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4)), group);
        var blocks = db.query("SELECT block_no, title, archived FROM class_block WHERE group_id = ? ORDER BY block_no",
                (rs, row) -> new Block(rs.getInt(1), rs.getString(2), rs.getInt(3) == 1), group);
        return new Group(group, name, students, lessons, reviews, active, enforce, blocks);
    }

    List<StudentBlock> blocks(String username) {
        return db.query("""
                SELECT g.id, g.group_name, b.block_no, b.title, g.active_block
                  FROM class_block b JOIN academy_group g ON g.id = b.group_id
                  JOIN enrollment e ON e.group_id = g.id
                 WHERE e.student_id = ? AND b.archived = 0 ORDER BY g.id, b.block_no
                """, (rs, row) -> new StudentBlock(rs.getLong(1), rs.getString(2),
                rs.getInt(3), rs.getString(4), rs.getInt(3) == rs.getInt(5)), users.idOf(username));
    }

    List<StudentLesson> lessons(String username) {
        long student = users.idOf(username);
        var histories = db.query(HISTORY + " WHERE a.student_id = ? " + HISTORY_ORDER,
                        AcademicQueries::attempt, student).stream()
                .collect(Collectors.groupingBy(Attempt::lessonId));
        return db.query(LESSONS + """
                 JOIN enrollment e ON e.group_id = g.id
                WHERE e.student_id = ? AND r.version_no = COALESCE((
                    SELECT MAX(a.lesson_version) FROM learning_attempt a
                     WHERE a.lesson_id = l.id AND a.student_id = e.student_id AND a.voided_at IS NULL
                ), l.current_version) ORDER BY g.id, l.display_order
                """, (rs, row) -> {
            long lesson = rs.getLong("id");
            var history = histories.getOrDefault(lesson, List.of());
            Stage stage = history.isEmpty() ? PRACTICE : history.getLast().stage();
            var step = step(history.isEmpty() ? Optional.empty() : Optional.of(history.getLast()), stage,
                    publications.sections(rs.getString("practice_sections_json")), rs.getInt("practice_size"),
                    rs.getInt("exam_size"));
            return new StudentLesson(lesson, rs.getString("group_name"), rs.getString("title"),
                    rs.getInt("display_order"), step.count(), rs.getInt("bank_size"),
                    stage, results(history), rs.getLong("group_id"),
                    rs.getInt("block_no"), Objects.toString(rs.getString("instructions"), ""),
                    publications.minutes(rs.getString("minutes_json")), rs.getInt("enforce_exit") == 1,
                    rs.getInt("version_no"), step.name(), step.index(), step.total());
        }, student);
    }

    Optional<Attempt> latest(long student, long lesson) {
        return db.query(HISTORY + " WHERE a.student_id = ? AND a.lesson_id = ? " + HISTORY_ORDER
                + " DESC FETCH FIRST 1 ROWS ONLY", AcademicQueries::attempt, student, lesson).stream().findFirst();
    }

    private static List<Result> results(List<Attempt> history) {
        return history.stream().filter(a -> a.activity == EXAM && a.finished && !a.pending)
                .map(a -> new Result(a.lessonId, a.id, a.correct, a.total,
                        Grading.passed(a.correct, a.total), a.version)).toList();
    }

    private static Attempt attempt(ResultSet rs, int row) throws SQLException {
        return new Attempt(rs.getLong("id"), rs.getLong("student_id"), rs.getLong("lesson_id"),
                Stage.valueOf(rs.getString("activity")), rs.getObject("finished_at") != null,
                rs.getInt("hits"), rs.getInt("item_count"), rs.getInt("lesson_version"), rs.getInt("waiting_count") > 0,
                rs.getInt("practice_step"), rs.getInt("practice_total"));
    }

    record Step(String name, int index, int total, int count) {}

    static Step step(Optional<Attempt> last, Stage stage, List<PracticeSection> sections, int practice, int exam) {
        if (stage != PRACTICE || sections.isEmpty()) {
            return new Step("", 1, 1, stage == PRACTICE ? practice : exam);
        }
        int index = last.map(a -> a.step + (a.finished ? 1 : 0)).orElse(1);
        var section = sections.get(index - 1);
        return new Step(section.name(), index, sections.size(), section.count());
    }

    record Attempt(long id, long studentId, long lessonId, Stage activity, boolean finished, int correct,
                   int total, int version, boolean pending, int step, int stepCount) {
        Stage stage() {
            if (!finished) return activity;
            if (pending) return REVIEW_PENDING;
            if (activity == PRACTICE && step < stepCount) return PRACTICE;
            if (activity == EXAM) return Grading.passed(correct, total) ? PASSED : REINFORCEMENT;
            return EXAM;
        }
    }
}
