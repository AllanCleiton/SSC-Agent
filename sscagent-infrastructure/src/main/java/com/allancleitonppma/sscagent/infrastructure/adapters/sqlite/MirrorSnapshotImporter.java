package com.allancleitonppma.sscagent.infrastructure.adapters.sqlite;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;

public class MirrorSnapshotImporter {

    private final MirrorDatabase database;

    public MirrorSnapshotImporter(MirrorDatabase database) {
        this.database = database;
    }

    public long importSnapshot(List<Pallet> pallets, List<StockBox> boxes, String source) throws IOException {
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                long snapshotId = insertSnapshot(connection, source);
                insertPallets(connection, snapshotId, pallets);
                insertBoxes(connection, snapshotId, boxes);

                //limpa o banco de dados:
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("DELETE FROM allocation_line");
                    statement.executeUpdate("DELETE FROM used_box");
                    statement.executeUpdate("DELETE FROM picking_run");
                }

                connection.commit();
                return snapshotId;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IOException("Erro ao importar snapshot: "
                    + e.getMessage(), e);
        }
    }

    private long insertSnapshot(Connection connection, String source)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO snapshot (imported_at, source) VALUES (?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, LocalDateTime.now().toString());
            statement.setString(2, source);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void insertPallets(Connection connection, long snapshotId,
                               List<Pallet> pallets) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR REPLACE INTO pallet (snapshot_id, pallet_id, "
                        + "product_code, sankhya_id, address, total_boxes, "
                        + "days_to_expire) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            for (Pallet pallet : pallets) {
                statement.setLong(1, snapshotId);
                statement.setString(2, normalizeCode(pallet.getPalletID()));
                statement.setString(3, normalizeCode(pallet.getProductCode()));
                statement.setString(4, pallet.getSankhyaId());
                statement.setString(5, addressText(pallet.getAddress()));
                statement.setInt(6, pallet.getExpectedBoxCount());
                statement.setInt(7, pallet.getDaysToExpire());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void insertBoxes(Connection connection, long snapshotId,
                             List<StockBox> boxes) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR REPLACE INTO box (snapshot_id, box_id, pallet_id, "
                        + "sankhya_id, integration_code, address, "
                        + "days_to_expire, expiration_date, packages, weight, production_date) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (StockBox box : boxes) {
                statement.setLong(1, snapshotId);
                statement.setString(2, box.getProductId());
                statement.setString(3, normalizeCode(box.getPalletId()));
                statement.setString(4, box.getSankhyaId() == null ? null : String.valueOf(box.getSankhyaId()));
                statement.setString(5, box.getIntegrationCode() == null ? null : String.valueOf(box.getIntegrationCode()));
                statement.setString(6, addressText(box.getAddress()));
                statement.setObject(7, box.getDaysToExpire());
                statement.setString(8, box.getExpirationDate() == null ? null : box.getExpirationDate().toString());
                statement.setObject(9, box.getPackages());
                statement.setObject(10, box.getNetWeight());
                statement.setString(11, box.getProductionDate() == null ? null : box.getProductionDate().toString());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private String addressText(com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address address) {
        if (address == null || "XXXXX".equals(address.getZone())) {
            return "SEM ENDEREÇO";
        }
        return address.getOriginal();
    }

    private String normalizeCode(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        boolean decimal = text.contains(",");
        String digits = text.replaceAll("\\D", "");
        if (decimal && digits.endsWith("00")) {
            digits = digits.substring(0, digits.length() - 2);
        }
        return digits;
    }
}