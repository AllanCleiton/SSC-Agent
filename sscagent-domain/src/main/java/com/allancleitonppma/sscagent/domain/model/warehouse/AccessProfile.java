package com.allancleitonppma.sscagent.domain.model.warehouse;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Perfil de acesso às posições, vindo do addressProfile.yaml.
 *
 * As chaves são o código da posição (01A, 01B, ..., 07C) e o
 * valor é o peso de dificuldade de acesso. Níveis e
 * profundidades são derivados das chaves: esta é a fonte
 * única dessa informação, a grade não declara outra.
 */
public record AccessProfile(Map<String, Integer> weights) {

    public AccessProfile {
        if (weights == null || weights.isEmpty()) {
            throw new IllegalArgumentException("Perfil de acesso vazio");
        }
        weights = Map.copyOf(weights);
        for (String key : weights.keySet()) {
            if (!key.equals("XXX") && !key.matches("\\d{2}[A-Z]")) {
                throw new IllegalArgumentException(
                        "Chave inválida no addressProfile: " + key);
            }
        }
        for (int level : levelsOf(weights)) {
            for (String depth : depthsOf(weights)) {
                String key = String.format("%02d%s", level, depth);
                if (!weights.containsKey(key)) {
                    throw new IllegalArgumentException(
                            "Falta a posição " + key + " no addressProfile");
                }
            }
        }
    }

    /** Níveis do maior para o menor: 7 no topo, 1 no chão. */
    public List<Integer> levels() {
        return levelsOf(weights);
    }

    /** Profundidades em ordem: A, B, C. */
    public List<String> depths() {
        return depthsOf(weights);
    }

    /** Peso de acesso da posição; desconhecida vai para o fim. */
    public int weight(String positionCode) {
        return weights.getOrDefault(positionCode, Integer.MAX_VALUE);
    }

    private static List<Integer> levelsOf(Map<String, Integer> weights) {
        return weights.keySet().stream()
                .filter(key -> !key.equals("XXX"))
                .map(key -> Integer.parseInt(key.substring(0, 2)))
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();
    }

    private static List<String> depthsOf(Map<String, Integer> weights) {
        return weights.keySet().stream()
                .filter(key -> !key.equals("XXX"))
                .map(key -> key.substring(2))
                .distinct()
                .sorted()
                .toList();
    }
}