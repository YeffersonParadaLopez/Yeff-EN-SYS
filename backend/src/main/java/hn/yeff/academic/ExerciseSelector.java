package hn.yeff.academic;

import java.util.*;

/** El historial pertenece a un solo alumno y a una sola sesión. */
final class ExerciseSelector {
    record Candidate(long id, String topic, int difficulty, long lastAttempt, String section) {
        Candidate(long id, String topic, int difficulty, long lastAttempt) {
            this(id, topic, difficulty, lastAttempt, "");
        }
    }

    record Target(String topic, String section, int errors) {}
    private ExerciseSelector() {}

    static List<Long> reinforce(List<Candidate> bank, List<Target> targets) {
        var selected = new LinkedHashSet<Long>();
        // Reservar primero el material específico para que los errores sin apartado no lo agoten.
        var ordered = targets.stream().sorted(Comparator.comparing(t -> t.section().isBlank())).toList();
        for (var target : ordered) {
            var eligible = bank.stream()
                    .filter(q -> q.topic().equals(target.topic()) && !selected.contains(q.id()))
                    .filter(q -> target.section().isBlank() || target.section().equals(q.section()))
                    .toList();
            selected.addAll(choose(eligible, Math.min(target.errors(), eligible.size()), Set.of()));
        }
        if (selected.isEmpty()) throw new IllegalStateException("Refuerzo sin material disponible.");
        var result = new ArrayList<>(selected);
        Collections.shuffle(result);
        return result;
    }

    static List<Long> choose(List<Candidate> bank, int count, Set<Long> previousExam) {
        var remaining = new ArrayList<>(bank);
        Collections.shuffle(remaining);
        var chosen = new ArrayList<Long>();
        var topics = new HashMap<String, Integer>();
        var difficulty = new HashMap<Integer, Integer>();

        // En un reintento evitamos repetir la evaluación aun si hubo refuerzo entre ambas pruebas.
        var priority = Comparator.comparing((Candidate q) -> previousExam.contains(q.id()))
                .thenComparingLong(Candidate::lastAttempt)
                .thenComparingInt(q -> topics.getOrDefault(q.topic(), 0))
                .thenComparingInt(q -> difficulty.getOrDefault(q.difficulty(), 0));
        while (chosen.size() < count) {
            Candidate item = remaining.stream()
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
