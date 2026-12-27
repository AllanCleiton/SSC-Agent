package com.allancleitonppma.sscagent.application.usecase;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.ports.WarehouseLayoutRepository;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.warehouse.AccessProfile;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LoadChamberView {

    private final WarehouseLayoutRepository layoutRepository;
    private final PalletReader palletReader;

    public LoadChamberView(WarehouseLayoutRepository layoutRepository,
                           PalletReader palletReader) {
        this.layoutRepository = layoutRepository;
        this.palletReader = palletReader;
    }

    public ChamberView load(String chamberCode) throws IOException {
        WarehouseLayout layout = layoutRepository.loadLayout();
        AccessProfile profile = layoutRepository.loadAccessProfile();

        WarehouseLayout.ChamberLayout chamber = layout.chambers().stream()
                .filter(candidate -> candidate.code().equals(chamberCode))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Câmara fora do layout: " + chamberCode));

        Map<ChamberView.PositionKey, List<Pallet>> byPosition =
                new LinkedHashMap<>();
        List<Pallet> outsideLayout = new ArrayList<>();

        for (Pallet pallet : palletReader.palletLoadAll()) {
            Address address = pallet.getAddress();
            if (address == null || !address.isAddressed()) {
                outsideLayout.add(pallet);
                continue;
            }
            if (!address.chamberCode().equals(chamberCode)) {
                continue;
            }
            ChamberView.PositionKey key = new ChamberView.PositionKey(
                    address.streetNumber(),
                    address.levelNumber(),
                    address.depth());
            if (key.street() < 1 || key.street() > chamber.streetCount()
                    || !profile.levels().contains(key.level())
                    || !profile.depths().contains(key.depth())) {
                outsideLayout.add(pallet);
                continue;
            }
            byPosition.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(pallet);
        }

        return new ChamberView(chamber, profile, byPosition, outsideLayout);
    }
}