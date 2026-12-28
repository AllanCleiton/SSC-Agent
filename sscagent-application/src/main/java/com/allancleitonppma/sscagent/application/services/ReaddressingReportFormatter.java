package com.allancleitonppma.sscagent.application.services;

import com.allancleitonppma.sscagent.domain.model.warehouse.ReaddressingMove;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Relatório de reendereçamento em texto: a lista de trocas
 * para executar no SAG, uma por linha.
 */
public class ReaddressingReportFormatter {

    public String format(String chamberName,
                         List<ReaddressingMove> moves) {
        StringBuilder report = new StringBuilder();
        report.append("REENDEREÇAMENTO — ").append(chamberName).append("\n");
        report.append("Gerado em ")
                .append(LocalDateTime.now().format(
                        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")))
                .append("\n");
        report.append("Movimentos: ").append(moves.size()).append("\n\n");

        int index = 1;
        for (ReaddressingMove move : moves) {
            report.append(index++).append(". Palete ")
                    .append(move.palletId())
                    .append(" (produto ").append(move.productCode())
                    .append("): ")
                    .append(move.fromAddress())
                    .append(" -> ")
                    .append(move.toAddress())
                    .append("\n");
        }
        return report.toString();
    }
}