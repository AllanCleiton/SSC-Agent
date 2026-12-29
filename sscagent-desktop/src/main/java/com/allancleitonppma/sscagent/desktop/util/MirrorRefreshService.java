package com.allancleitonppma.sscagent.desktop.util;

import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderStockBox;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorSnapshotImporter;

import java.io.IOException;
import java.nio.file.Path;

public class MirrorRefreshService {

    public void refreshFromExcel() throws IOException {
        var palletReader = new ExcelLoaderPallet(Path.of("Data", "Pallet.xls"));
        var boxReader = new ExcelLoaderStockBox(Path.of("Data", "StockBox.xls"));

        MirrorDatabase mirror = new MirrorDatabase(Path.of("Data", "espelho.db"));

        new MirrorSnapshotImporter(mirror).importSnapshot(palletReader.palletLoadAll(), boxReader.loadAllBoxes(), "Planilhas Data");
    }


    /**
     * Sincroniza o espelho a partir de uma fonte externa (o banco
     * da empresa), pedindo paletes e caixas pelas portas que já
     * existem. Quem monta o adaptador é a borda da aplicação;
     * aqui dentro não se sabe se veio do SAG, de planilha ou de
     * outro ERP. A baixa continua só no espelho: aqui só lemos
     * a foto nova e importamos.
     */
    public String refreshFromExternal(PalletReader palletReader,
                                      StockBoxReader boxReader,
                                      String source) throws IOException {
        MirrorDatabase database = new MirrorDatabase(Path.of("Data", "espelho.db"));
        new MirrorSnapshotImporter(database).importSnapshot(
                palletReader.palletLoadAll(), boxReader.loadAllBoxes(), source);
        return source;
    }
}
