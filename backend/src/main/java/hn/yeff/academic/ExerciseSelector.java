package hn.yeff.academic;

import java.util.*;

/** El historial pertenece a un solo alumno y a una sola sesión. */
final class ExerciseSelector {
    record Candidate(long id, String topic, int difficulty, long lastAttempt) {}
    private ExerciseSelector() {}

    static List<Long> choose(List<Candidate> bank, int count, Map<String, Integer> reinforcement,
                             Set<Long> previousExam) {
        var remaining = new ArrayList<>(bank);
        Collections.shuffle(remaining);
        var chosen = new ArrayList<Long>();
        var topics = new HashMap<String, Integer>();
        var difficulty = new HashMap<Integer, Integer>();

        // Un error equivale a un ejercicio del mismo tema en el refuerzo.
        int required = reinforcement.isEmpty() ? count
                : reinforcement.values().stream().mapToInt(Integer::intValue).sum();
        // En un reintento evitamos repetir la evaluación aun si hubo refuerzo entre ambas pruebas.
        var priority = Comparator.comparing((Candidate q) -> previousExam.contains(q.id()))
                .thenComparingLong(Candidate::lastAttempt)
                .thenComparingInt(q -> topics.getOrDefault(q.topic(), 0))
                .thenComparingInt(q -> difficulty.getOrDefault(q.difficulty(), 0));
        while (chosen.size() < required) {
            Candidate item = remaining.stream()
                    .filter(q -> reinforcement.isEmpty() ||
                            topics.getOrDefault(q.topic(), 0) < reinforcement.getOrDefault(q.topic(), 0))
                    .min(priority)
                    .orElseThrow(() -> new IllegalStateException("Banco insuficiente para este intento."));
            chosen.add(item.id());
            remaining.remove(item);
            topics.merge(item.topic(), 1, Integer::sum);
            difficulty.merge(item.difficulty(), 1, Integer::sum);
        }
        Collections.shuffle(chosen);
        return chosen;
    }
}
