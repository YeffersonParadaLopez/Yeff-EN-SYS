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

    record CommonError(@NotBlank @Size(max = 250) String answer,
                       @NotBlank @Size(max = 500) String explanation) {}

    // El editor puede guardar datos incompletos. Al publicar se comprueba el conjunto completo.
    record NewQuestion(@NotNull @Size(max = 500) String prompt,
                       @NotNull @Size(max = 80) String topic,
                       @NotNull @Size(max = 12) List<@NotNull @Size(max = 250) String> answers,
                       @NotNull @Size(max = 500) String explanation,
                       @Min(1) @Max(3) Integer difficulty,
                       @Pattern(regexp = "[A-Z_]{1,40}") String type,
                       @Size(max = 40) List<@NotBlank @Size(max = 250) String> options,
                       @Size(max = 100) String section,
                       Boolean caseSensitive, Boolean punctuationSensitive, Boolean spaceSensitive,
                       @Size(max = 12) List<@NotNull @Valid CommonError> commonErrors,
                       @Size(max = 100) String skill, @Size(max = 100) String objective,
                       @Size(max = 100) String errorType, @Size(max = 100) String reinforcementSection) {
        NewQuestion {
            if (difficulty == null) difficulty = 1;
            if (type == null) type = "TEXT";
            if (options == null) options = List.of();
            if (section == null) section = "";
            if (caseSensitive == null) caseSensitive = false;
            if (punctuationSensitive == null) punctuationSensitive = true;
            if (spaceSensitive == null) spaceSensitive = false;
            if (commonErrors == null) commonErrors = List.of();
            if (skill == null) skill = "";
            if (objective == null) objective = "";
            if (errorType == null) errorType = "";
            if (reinforcementSection == null) reinforcementSection = "";
        }

        NewQuestion(String prompt, String topic, List<String> answers, String explanation, Integer difficulty) {
            this(prompt, topic, answers, explanation, difficulty, null, null, null, null, null, null, null,
                    null, null, null, null);
        }

        NewQuestion withAnswers(List<String> variants) {
            return new NewQuestion(prompt, topic, variants, explanation, difficulty, type, options,
                    section, caseSensitive, punctuationSensitive, spaceSensitive, commonErrors,
                    skill, objective, errorType, reinforcementSection);
        }
    }

    record Minutes(@Min(0) @Max(180) int video, @Min(0) @Max(180) int guided,
                   @Min(0) @Max(180) int intensive, @Min(0) @Max(180) int integration,
                   @Min(0) @Max(180) int exam) {}

    record PracticeSection(@NotBlank @Size(max = 100) String name, @Min(1) @Max(50) int count) {
        PracticeSection {
            if (name != null) name = name.strip();
        }
    }

    record NewLesson(@NotBlank @Size(max = 100) String title,
                     @NotNull @Size(max = 200) List<@NotNull @Valid NewQuestion> questions,
                     @Min(1) @Max(50) Integer questionsPerAttempt,
                     @Size(max = 1000) String instructions, @Valid Minutes minutes,
                     @Size(max = 200) List<@NotNull @Valid NewQuestion> examQuestions,
                     @Min(1) @Max(50) Integer examQuestionsPerAttempt,
                     @Size(max = 50) List<@NotNull @Valid PracticeSection> practiceSections) {
        NewLesson {
            if (practiceSections == null) practiceSections = List.of();
            if (instructions == null) instructions = "";
            if (minutes == null) minutes = new Minutes(10, 20, 35, 10, 15);
            if (examQuestions == null) examQuestions = List.of();
            if (questionsPerAttempt == null && questions != null) questionsPerAttempt = Math.clamp(questions.size(), 1, 50);
            if (examQuestionsPerAttempt == null) {
                examQuestionsPerAttempt = examQuestions.isEmpty() ? questionsPerAttempt : Math.min(50, examQuestions.size());
            }
        }

        NewLesson(String title, List<NewQuestion> questions, Integer questionsPerAttempt) {
            this(title, questions, questionsPerAttempt, null, null, null, null, null);
        }
    }

    record Title(@NotBlank @Size(max = 100) String title) {}
    record Move(@Min(1) @Max(30) int position) {}
    record Destination(@Positive long groupId, @Positive int blockNo) {}
    record ImportBatch(@NotEmpty @Size(max = 30) List<@NotNull @Valid NewLesson> lessons, boolean publish) {}
    record Policy(@NotNull Boolean enforceExit) {}
    record Decision(@NotNull Boolean accept, boolean addVariant) {}
    record Exit(@NotBlank @Size(max = 100) String reason) {}
    record Answer(@Positive long questionId, @NotBlank @Size(max = 250) String answer) {}
    record Submission(@NotEmpty @Size(max = 50) List<@NotNull @Valid Answer> answers) {}

    record Block(int number, String title, boolean archived) {}
    record StudentBlock(long groupId, String groupName, int number, String title, boolean active) {}
    record Group(long id, String name, List<RosterItem> students, List<Lesson> lessons, List<Review> reviews,
                 int activeBlock, boolean enforceExit, List<Block> blocks) {}
    record CatalogEntry(long id, String title, int position, int version, boolean hasDraft, boolean archived) {}
    record Version(int version, String title) {}
    record Created(long id) {}

    record RosterItem(long id, String username, String displayName,
                      int passed, int progress, List<Result> results) {}

    record Lesson(long id, String title, int position, int questionCount, int bankSize) {}
    record Review(long id, String displayName, String topic, long lessonId) {}
    record Result(long lessonId, long attemptId, int correct, int total, boolean passed, int version) {}

    enum Stage { PRACTICE, EXAM, REINFORCEMENT, REVIEW_PENDING, PASSED }
    record StudentLesson(long id, String groupName, String title, int position, int questionCount,
                         int bankSize, Stage status, List<Result> results, long groupId, int blockNo,
                         String instructions, Minutes minutes, boolean enforceExit, int version,
                         String sectionName, int sectionIndex, int sectionCount) {}
    record Question(long id, String prompt, String type, List<String> options, String section) {}
    record Activity(long attemptId, Stage mode, List<Question> questions, boolean enforceExit,
                    String sectionName, int sectionIndex, int sectionCount) {}
    record Correction(boolean correct, String expected, String explanation, boolean finished) {}
    record Feedback(long questionId, boolean correct, String expected, String explanation, boolean pending) {}
    record Grade(long lessonId, long attemptId, int correct, int total, boolean passed,
                 List<Feedback> feedback, boolean pending) {}
    record Pending(long attemptId, long questionId, String displayName, String title,
                   String prompt, String answer, String expected) {}
    record Incident(long attemptId, String displayName, String title, String reason,
                    String occurredAt, boolean reviewed) {}
}
