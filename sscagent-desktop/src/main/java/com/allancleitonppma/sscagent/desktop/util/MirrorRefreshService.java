package com.allancleitonppma.sscagent.desktop.util;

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
     * Diz se o banco da empresa está configurado e respondendo.
     * Por enquanto sempre false: a conexão ainda não existe,
     * então o Refresh importa das planilhas.
     */
    public boolean isDatabaseConnected() {
        return false;
    }
}
