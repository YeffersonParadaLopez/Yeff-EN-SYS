package hn.yeff.academic;

import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

import static hn.yeff.academic.AcademicApi.*;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/teacher")
class ReviewController {
    private final ReviewService reviews;

    ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/groups/{group}/pending")
    List<Pending> pending(Principal user, @PathVariable long group) {
        return reviews.pending(user.getName(), group);
    }

    @PostMapping("/attempts/{id}/questions/{question}/decide")
    @ResponseStatus(NO_CONTENT)
    void decide(Principal user, @PathVariable long id, @PathVariable long question, @RequestBody @Valid Decision decision) {
        reviews.decide(user.getName(), id, question, decision);
    }

    @GetMapping("/groups/{group}/incidents")
    List<Incident> incidents(Principal user, @PathVariable long group) {
        return reviews.incidents(user.getName(), group);
    }

    @PostMapping("/incidents/{id}/resolve")
    @ResponseStatus(NO_CONTENT)
    void resolve(Principal user, @PathVariable long id) {
        reviews.resolve(user.getName(), id);
    }
}
