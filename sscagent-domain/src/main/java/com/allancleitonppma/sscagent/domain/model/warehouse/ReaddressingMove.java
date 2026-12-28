package com.allancleitonppma.sscagent.domain.model.warehouse;

/**
 * Um movimento de reendereçamento: qual palete sai de qual
 * endereço e vai para qual endereço, no formato do SAG.
 */
public record ReaddressingMove(
        String palletId,
        String productCode,
        String fromAddress,
        String toAddress) {
}