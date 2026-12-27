package hn.yeff.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** El formato de lectura del alumno nunca expone las respuestas del banco. */
final class AcademicApi {
    private AcademicApi() {}

    record NewGroup(@NotBlank @Size(max = 100) String name) {}

    record NewStudent(@NotBlank @Size(max = 40) String username,
                      @NotBlank @Size(max = 80) String displayName,
                      @NotBlank @Size(min = 12, max = 128) String password) {}

    record NewQuestion(@NotBlank @Size(max = 500) String prompt,
                       @NotBlank @Size(max = 80) String topic,
                       @NotEmpty @Size(max = 12) List<@NotBlank @Size(max = 250) String> answers,
                       @NotBlank @Size(max = 500) String explanation,
                       @Min(1) @Max(3) Integer difficulty) {}

    record NewLesson(@NotBlank @Size(max = 100) String title,
                     @NotEmpty @Size(max = 50) List<@NotNull @Valid NewQuestion> questions,
                     @Min(1) @Max(50) Integer questionsPerAttempt) {}

    record Answer(@Positive long questionId, @NotBlank @Size(max = 250) String answer) {}
    record Submission(@NotEmpty @Size(max = 50) List<@NotNull @Valid Answer> answers) {}

    record Group(long id, String name, List<RosterItem> students,
                 List<Lesson> lessons, List<Review> reviews) {}

    record RosterItem(long id, String username, String displayName,
                      int passed, int progress, List<Result> results) {}

    record Lesson(long id, String title, int position, int questionCount, int bankSize) {}
    record Review(long id, String displayName, String topic, long lessonId) {}
    record Result(long lessonId, long attemptId, int correct, int total, boolean passed) {}

    enum Stage { PRACTICE, EXAM, REINFORCEMENT, PASSED }
    record StudentLesson(long id, String groupName, String title, int position, int questionCount,
                         int bankSize, Stage status, List<Result> results) {}
    record Question(long id, String prompt) {}
    record Activity(long attemptId, Stage mode, List<Question> questions) {}
    record Correction(boolean correct, String expected, String explanation, boolean finished) {}
    record Feedback(long questionId, boolean correct, String expected, String explanation) {}
    record Grade(long lessonId, long attemptId, int correct, int total, boolean passed,
                 List<Feedback> feedback) {}
}
