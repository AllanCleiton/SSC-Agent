package com.allancleitonppma.sscagent.domain.model.warehouse;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Desenho configurável do armazém: quais câmaras existem e
 * quantas ruas cada uma tem.
 *
 * Níveis, profundidades e pesos de acesso NÃO moram aqui:
 * eles já vivem no addressProfile, que é a fonte única
 * dessa informação.
 */
public record WarehouseLayout(List<ChamberLayout> chambers) {

    public WarehouseLayout {
        if (chambers == null || chambers.isEmpty()) {
            throw new IllegalArgumentException(
                    "O layout precisa de ao menos uma câmara");
        }
        chambers = List.copyOf(chambers);
        long distinct = chambers.stream()
                .map(ChamberLayout::code)
                .distinct()
                .count();
        if (distinct != chambers.size()) {
            throw new IllegalArgumentException(
                    "Código de câmara duplicado no layout");
        }
    }

    public record ChamberLayout(
            String code,
            String name,
            int streetCount) {

        public ChamberLayout {
            if (code == null || code.isBlank()) {
                throw new IllegalArgumentException("Câmara sem código");
            }
            if (name == null || name.isBlank()) {
                name = code;
            }
            if (streetCount < 1) {
                throw new IllegalArgumentException(
                        "Câmara " + code + " sem ruas");
            }
        }

        /** Ruas da câmara, da primeira até a última. */
        public List<Integer> streets() {
            return IntStream.rangeClosed(1, streetCount)
                    .boxed()
                    .toList();
        }
    }
}