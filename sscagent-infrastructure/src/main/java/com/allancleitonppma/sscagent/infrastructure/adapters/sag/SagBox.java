package com.allancleitonppma.sscagent.infrastructure.adapters.sag;

import java.time.LocalDate;

public record SagBox(String boxId, String palletId, String sankhyaId,
                     String integrationCode, String address, int daysToExpire,
                     LocalDate expirationDate, int packages, double weight,
                     LocalDate productionDate) {
}