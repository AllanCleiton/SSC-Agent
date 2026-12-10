package com.allancleitonppma.sscagent.application.usecase;

import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import java.util.HashSet;
import java.util.Set;

import java.io.IOException;
import java.util.List;

public class ImportPallet {
    private final PalletReader palletReader;

    public ImportPallet(PalletReader palletReader) {
        this.palletReader = palletReader;
    }

    public Pallet LoadPallet(String idPallet) throws IOException {
        return  palletReader.palletLoad(idPallet);
    }

    public List<Pallet> palletLoadAll(String idPallet) throws IOException {
        return  palletReader.palletLoadAll(idPallet);
    }

    public List<Pallet> palletLoadAll() throws IOException {
        return  palletReader.palletLoadAll();
    }

    public Set<String> occupiedAddresses() throws IOException {
        Set<String> ocupados = new HashSet<>();
        for (Pallet pallet : palletLoadAll()) {
            if (pallet.getExpectedBoxCount() > 0
                    && pallet.getAddress() != null
                    && pallet.getAddress().getOriginal() != null
                    && !pallet.getAddress().getOriginal().isBlank()) {
                ocupados.add(pallet.getAddress().getOriginal().trim());
            }
        }
        return ocupados;
    }


}
