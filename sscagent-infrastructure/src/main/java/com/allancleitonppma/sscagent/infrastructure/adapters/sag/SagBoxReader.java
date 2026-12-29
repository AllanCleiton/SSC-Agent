package com.allancleitonppma.sscagent.infrastructure.adapters.sag;

import com.allancleitonppma.sscagent.application.ports.StockSnapshotReader;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.Utils.DefaultAddressParser;
import com.allancleitonppma.sscagent.infrastructure.config.AddressProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.dto.AddressPattern;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SagBoxReader implements StockSnapshotReader {

    private final SagConnection sagConnection;
    private final SagDatabaseConfig config;

    public SagBoxReader(SagConnection sagConnection, SagDatabaseConfig config) {
        this.sagConnection = sagConnection;
        this.config = config;
    }

    public List<SagBox> readAll() throws SQLException {
        String companyFilter = config.company().isBlank() ? "ABGEAPON.PEMPAPON = retopemp()" : "ABGEAPON.PEMPAPON = ?";

        String sql = """
                SELECT ABGEAPON.CODIAPON, ABGEAPON.CODIPALE,
                       PROD.INTEPROD, PROD.APONPROD,
                       CASE WHEN ABGELOCA.CODILOCA IS NULL THEN 'SEM ENDEREÇO'
                            ELSE ABGELOCA.NOMELOCA END,
                       DATEDIFF(day, GETDATE(), ABGEAPON.DTVLAPON),
                       ABGEAPON.DTVLAPON, ABGEAPON.PACOAPON,
                       ABGEAPON.LIQUAPON, ABGEAPON.DATAINTE
                FROM ABGEAPON
                LEFT JOIN POGEPROD PROD ON PROD.CODIPROD = ABGEAPON.CODIPROD
                LEFT JOIN ABGEPALE ON ABGEAPON.CODIPALE = ABGEPALE.CODIPALE
                LEFT JOIN ABGELOCA ON ABGELOCA.CODILOCA = ABGEPALE.CODILOCA
                WHERE %s AND ABGEAPON.BASIAPON IS NULL
                """.formatted(companyFilter);

        List<SagBox> boxes = new ArrayList<>();

        try (Connection connection = sagConnection.open();

             PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!config.company().isBlank()) {
                statement.setString(1, config.company());
            }

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    boxes.add(new SagBox(
                            rs.getString(1), rs.getString(2),
                            rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getInt(6),
                            toLocalDate(rs.getDate(7)), rs.getInt(8),
                            rs.getDouble(9), toLocalDate(rs.getDate(10))));
                }
            }
        }
        return boxes;
    }

    private java.time.LocalDate toLocalDate(Date date) {
        return date == null ? null : date.toLocalDate();
    }


    @Override
    public Snapshot readSnapshot() throws IOException {
        try {
            List<StockBox> boxes = new ArrayList<>();
            for (SagBox sagBox : readAll()) {
                boxes.add(toStockBox(sagBox));
            }
            return new Snapshot(derivePallets(boxes), boxes, "SAG");
        } catch (SQLException e) {
            throw new IOException("Erro ao ler estoque do SAG: "
                    + e.getMessage(), e);
        }
    }

    /**
     * Testa a conexão com o banco do SAG usando a configuração
     * carregada. Sem configuração ou sem resposta, retorna false
     * e a tela oferece o carregamento pelas planilhas.
     */
    @Override
    public boolean isAvailable() {
        return config.isConfigured() && sagConnection.test();
    }

    private StockBox toStockBox(SagBox sagBox) throws IOException {
        StockBox box = new StockBox();
        box.productId = sagBox.boxId();
        box.palletId = sagBox.palletId();
        box.SankhyaId = parseLong(sagBox.sankhyaId());
        box.integrationCode = parseLong(sagBox.integrationCode());
        box.productCode = sagBox.integrationCode();
        box.address = parseAddress(sagBox.address());
        box.daysToExpiry = sagBox.daysToExpire();
        box.expirationDate = sagBox.expirationDate();
        box.productionDate = sagBox.productionDate();
        box.packages = sagBox.packages();
        box.NetWeight = sagBox.weight();
        return box;
    }

    private List<Pallet> derivePallets(List<StockBox> boxes) {
        Map<String, List<StockBox>> byPallet = new LinkedHashMap<>();
        for (StockBox box : boxes) {
            if (box.palletId != null && !box.palletId.isBlank()) {
                byPallet.computeIfAbsent(box.palletId, k -> new ArrayList<>())
                        .add(box);
            }
        }
        List<Pallet> pallets = new ArrayList<>();
        for (Map.Entry<String, List<StockBox>> entry : byPallet.entrySet()) {
            List<StockBox> palletBoxes = entry.getValue();
            StockBox first = palletBoxes.get(0);
            Pallet pallet = new Pallet();
            pallet.setPalletID(entry.getKey());
            pallet.setProductCode(first.productCode);
            pallet.setSankhyaId(first.SankhyaId == null ? null
                    : String.valueOf(first.SankhyaId));
            pallet.setAddress(first.address);
            pallet.setExpectedBoxCount(palletBoxes.size());
            pallet.setDaysToExpire(palletBoxes.stream()
                    .mapToInt(b -> b.daysToExpiry).min().orElse(0));
            pallets.add(pallet);
        }
        return pallets;
    }

    private Address parseAddress(String address) throws IOException {
        Map<String, Integer> profile = new AddressProfileLoader()
                .load(Path.of("Data", "addressProfile.yaml"))
                .getAddressProfile();
        return new DefaultAddressParser(new AddressPattern("CAM", "R", "A"), profile)
                .parse(address);
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}