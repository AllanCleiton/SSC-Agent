package com.allancleitonppma.sscagent.application.model;

import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.warehouse.AccessProfile;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;

import java.util.List;
import java.util.Map;

/**
 * Visão de uma câmara pronta para a grade: a estrutura, o
 * perfil de acesso e os paletes ocupando cada posição.
 *
 * Uma posição pode ter mais de um palete na lista: o SAG
 * permite dois paletes no mesmo endereço, e a grade precisa
 * mostrar o conflito em vez de esconder um deles.
 */
public record ChamberView(
        WarehouseLayout.ChamberLayout chamber,
        AccessProfile accessProfile,
        Map<PositionKey, List<Pallet>> palletsByPosition,
        List<Pallet> outsideLayout) {

    /** Identidade de uma posição dentro da câmara. */
    public record PositionKey(int street, int level, String depth) {
    }

    public List<Pallet> palletsAt(int street, int level, String depth) {
        return palletsByPosition.getOrDefault(
                new PositionKey(street, level, depth), List.of());
    }
}