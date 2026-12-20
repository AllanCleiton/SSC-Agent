package com.allancleitonppma.sscagent.domain.model.entities.orderEntities;

/**
 * Identidade de um pedido do romaneio: sequência + cliente.
 *
 * <p>Viaja junto do item desde o PDF até o {@code PickingMap}, para o
 * mapa especial (condição ou cliente com regra) poder mostrar de quem
 * são as caixas na coleta física. Um item consolidado pode carregar
 * várias identidades (mapa comum ou mesmo cliente em várias
 * sequências); pedido com condição nunca mescla sequências
 * diferentes, então o mapa especial dele tem uma identidade só.</p>
 */
public record OrderIdentity(Integer sequence, Long customerId) {
}
