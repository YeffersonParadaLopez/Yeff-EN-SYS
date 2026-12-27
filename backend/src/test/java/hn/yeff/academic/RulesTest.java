package hn.yeff.academic;

import java.util.*;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

import static hn.yeff.academic.ExerciseSelector.*;
import static org.assertj.core.api.Assertions.assertThat;

class RulesTest {
    @Test
    void gradeThresholdIsExact() {
        assertThat(Grading.passed(16, 20)).isTrue();
        assertThat(Grading.passed(15, 20)).isFalse();
        assertThat(Grading.passed(7999, 10000)).isFalse();
        assertThat(Grading.passed(0, 0)).isFalse();
    }

    @Test
    void gradingAcceptsConfiguredAlternativesAndPreservesPunctuation() {
        var choices = List.of("The children are playing.", "The kids are playing.");
        assertThat(Grading.matches(" THE kids   are PLAYING. ", choices)).isTrue();
        assertThat(Grading.matches("The kids are playing?", choices)).isFalse();
        assertThat(Grading.matches("The boys are playing.", choices)).isFalse();
    }

    @Test
    void fiftyQuestionsInBatchesOfFifteenExhaustTheBankThenReuseTheOldest() {
        var history = new HashMap<Long, Long>();
        for (long round = 1; round <= 4; round++) {
            var bank = LongStream.range(1, 51).mapToObj(id -> new Candidate(id,
                    "Tema " + id % 3, (int) (id % 3 + 1), history.getOrDefault(id, 0L))).toList();
            var batch = choose(bank, 15, Map.of(), Set.of());
            assertThat(batch).hasSize(15).doesNotHaveDuplicates();
            if (round == 1) {
                assertThat(batch.stream().filter(id -> id % 3 == 1).count()).isEqualTo(5);
            }
            if (round <= 3) {
                assertThat(batch).noneMatch(history::containsKey);
            } else {
                assertThat(batch.stream().filter(history::containsKey).count()).isEqualTo(10);
                assertThat(batch).allMatch(id -> history.getOrDefault(id, 0L) <= 1);
            }
            for (long id : batch) history.put(id, round);
        }
        assertThat(history).hasSize(50);
    }

    @Test
    void reinforcementUsesOnlyMissedTopicsAndPrefersNewQuestions() {
        var bank = List.of(new Candidate(1, "Plural", 1, 3),
                new Candidate(2, "Plural", 1, 0), new Candidate(3, "Saludos", 1, 0));
        assertThat(choose(bank, 2, Map.of("Plural", 1), Set.of())).containsExactly(2L);
    }
}
