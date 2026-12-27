package hn.yeff.academic;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/student")
class StudentController {
    private final AttemptService attempts;
    private final AcademicQueries queries;

    StudentController(AttemptService attempts, AcademicQueries queries) {
        this.attempts = attempts;
        this.queries = queries;
    }

    @GetMapping("/blocks")
    List<StudentBlock> blocks(Principal principal) {
        return queries.blocks(principal.getName());
    }

    @PostMapping("/attempts/{id}/exit")
    @ResponseStatus(NO_CONTENT)
    void exit(Principal principal, @PathVariable long id, @RequestBody @Valid Exit event) {
        attempts.exit(principal.getName(), id, event);
    }

    @GetMapping("/lessons")
    List<StudentLesson> lessons(Principal principal) {
        return queries.lessons(principal.getName());
    }

    @PostMapping("/lessons/{id}/start")
    Activity start(Principal principal, @PathVariable long id) {
        return attempts.start(principal.getName(), id);
    }

    @PostMapping("/attempts/{id}/answer")
    Correction answer(Principal principal, @PathVariable long id, @RequestBody @Valid Answer answer) {
        return attempts.answer(principal.getName(), id, answer);
    }

    @PostMapping("/attempts/{id}/submit")
    Grade submit(Principal principal, @PathVariable long id, @RequestBody @Valid Submission submission) {
        return attempts.submit(principal.getName(), id, submission);
    }

    @PostMapping("/attempts/{id}/questions/{questionId}/review")
    @ResponseStatus(NO_CONTENT)
    void request(Principal principal, @PathVariable long id, @PathVariable long questionId) {
        attempts.requestReview(principal.getName(), id, questionId);
    }
}
