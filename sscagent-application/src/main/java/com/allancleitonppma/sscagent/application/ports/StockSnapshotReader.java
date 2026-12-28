package com.allancleitonppma.sscagent.application.ports;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.io.IOException;
import java.util.List;

public interface StockSnapshotReader {

    Snapshot readSnapshot() throws IOException;

    /**
     * Diz se a fonte externa está configurada e respondendo.
     * Não lança exceção: qualquer falha de configuração ou de rede
     * significa simplesmente "indisponível", e quem chama decide
     * o que fazer com essa informação.
     */
    boolean isAvailable();

    record Snapshot(List<Pallet> pallets, List<StockBox> boxes, String source) {
    }
}