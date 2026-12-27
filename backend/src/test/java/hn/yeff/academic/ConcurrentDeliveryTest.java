package hn.yeff.academic;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static hn.yeff.academic.AcademicApi.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Base efímera separada. Cada hilo abre una transacción real contra el mismo alumno. */
@SpringBootTest
class ConcurrentDeliveryTest {
    @Autowired ClassroomService classes;
    @Autowired AcademicQueries queries;
    @Autowired AttemptService attempts;
    @Autowired JdbcTemplate db;

    @Test
    void concurrentTabsCannotDuplicateAttemptsGradesOrReviewRequests() throws Exception {
        classes.create("profesor", new NewGroup("Prueba concurrente"));
        long group = queries.groups("profesor").getFirst().id();
        classes.enroll("profesor", group, new NewStudent("alumno", "Demo", UUID.randomUUID().toString()));
        var question = new NewQuestion("Hola", "Saludos", List.of("Hello"), "Usá Hello para saludar.", 1);
        classes.publish("profesor", group, new NewLesson("Prueba", List.of(question), 1));
        long lesson = queries.lessons("alumno").getFirst().id();

        var practice = twice(() -> attempts.start("alumno", lesson));
        var answer = new Answer(practice.questions().getFirst().id(), "Hello");
        twice(() -> attempts.answer("alumno", practice.attemptId(), answer));
        var exam = twice(() -> attempts.start("alumno", lesson));
        var grade = twice(() -> attempts.submit("alumno", exam.attemptId(), new Submission(List.of(answer))));
        assertThat(grade.passed()).isTrue();
        twice(() -> {
            attempts.requestReview("alumno", exam.attemptId(), answer.questionId());
            return true;
        });

        assertThat(db.queryForObject("SELECT COUNT(*) FROM learning_attempt", Integer.class)).isEqualTo(2);
        var dashboard = queries.groups("profesor").getFirst();
        assertThat(dashboard.students().getFirst().results()).hasSize(1);
        assertThat(dashboard.reviews()).hasSize(1);
    }

    private static <T> T twice(Callable<T> action) throws Exception {
        var barrier = new CyclicBarrier(2);
        Callable<T> simultaneous = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return action.call();
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(simultaneous);
            var second = threads.submit(simultaneous);
            T value = first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(value);
            return value;
        }
    }
}
