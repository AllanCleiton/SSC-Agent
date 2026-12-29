package com.allancleitonppma.sscagent.application.ports;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;


import java.io.IOException;
import java.util.List;

public interface StockBoxReader {
    StockBox  StockBoxLoad(String idProduct) throws IOException;

    List<StockBox> StockBoxLoadAll(String idProduct) throws IOException;

    List<StockBox> loadAllForPallet(String idPallet) throws IOException;

    /**
     * Carrega todas as caixas do estoque, sem filtro de produto.
     * É o que a importação do espelho usa para tirar a foto
     * completa, venha ela da planilha ou do banco da empresa.
     */
    List<StockBox> loadAllBoxes() throws IOException;
}
