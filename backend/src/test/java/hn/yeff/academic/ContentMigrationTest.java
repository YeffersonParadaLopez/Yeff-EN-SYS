package hn.yeff.academic;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class ContentMigrationTest {
    @Test
    void updatePreservesOldQuestionsAttemptsAnswersAndPositions() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=Oracle;DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(ds).target("2").load().migrate();
        var db = new JdbcTemplate(ds);
        db.update("""
                INSERT INTO app_user(username, display_name, password_hash, role)
                VALUES('docente', 'Docente', ?, 'TEACHER'), ('escolar', 'Estudiante', ?, 'STUDENT')
                """, UUID.randomUUID().toString(), UUID.randomUUID().toString());
        db.update("INSERT INTO academy_group(id, teacher_id, group_name) VALUES(1, 1, 'Ejemplo')");
        db.update("INSERT INTO class_block(group_id, block_no, title) VALUES(1, 1, 'Bloque 1')");
        db.update("INSERT INTO enrollment(group_id, student_id) VALUES(1, 2)");
        db.update("INSERT INTO lesson(id, group_id, block_no, lesson_no, title, batch_size) VALUES(2, 1, 1, 2, 'Saludos', 1)");
        db.update("""
                INSERT INTO bank_question(id, lesson_id, prompt, topic, explanation, difficulty)
                VALUES(3, 2, 'Hola', 'Saludos', 'Hello es un saludo.', 1)
                """);
        db.update("INSERT INTO accepted_answer(question_id, variant_no, answer_text) VALUES(3, 1, 'Hello')");
        db.update("""
                INSERT INTO learning_attempt(id, student_id, lesson_id, activity, finished_at)
                VALUES(4, 2, 2, 'EXAM', CURRENT_TIMESTAMP)
                """);
        db.update("""
                INSERT INTO attempt_item(attempt_id, item_no, question_id, response_text, is_correct)
                VALUES(4, 1, 3, 'Hello', 1)
                """);
        Flyway.configure().dataSource(ds).target("8").load().migrate();
        int matches = db.queryForObject("""
                SELECT COUNT(*) FROM learning_attempt a
                JOIN lesson l ON l.id = a.lesson_id
                JOIN lesson_release r ON r.lesson_id = l.id AND r.version_no = a.lesson_version
                JOIN attempt_item i ON i.attempt_id = a.id
                JOIN bank_question q ON q.id = i.question_id AND q.version_no = r.version_no
                WHERE l.display_order = 2 AND l.current_version = 1 AND r.title = 'Saludos'
                  AND a.voided_at IS NULL AND a.practice_step = 1 AND a.practice_total = 1
                  AND q.reinforcement_section IS NULL AND r.practice_sections_json IS NULL AND i.response_text = 'Hello' AND i.is_correct = 1 AND i.pending_review = 0
                """, Integer.class);
        assertThat(matches).isOne();
    }
}
