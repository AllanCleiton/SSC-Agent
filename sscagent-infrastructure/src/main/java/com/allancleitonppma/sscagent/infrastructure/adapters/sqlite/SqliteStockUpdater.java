package com.allancleitonppma.sscagent.infrastructure.adapters.sqlite;

import com.allancleitonppma.sscagent.application.ports.StockUpdate;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;

public class SqliteStockUpdater implements StockUpdate {

    private final MirrorDatabase database;

    public SqliteStockUpdater(MirrorDatabase database) {
        this.database = database;
    }

    @Override
    public void applyMap(PickingMap map) throws IOException {
        boolean byPallets = !map.getPallets().isEmpty();
        boolean byBoxes = !map.getBoxes().isEmpty();
        if (!byPallets && !byBoxes) {
            throw new IOException("mapa sem paletes e sem caixas "
                    + "(pendência, nada para baixar)");
        }
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                long runId = insertRun(connection);
                if (byPallets) {
                    for (Pallet pallet : map.getPallets()) {
                        boolean partial = map.getPalletToRemoveBoxes() != null && sameId(map.getPalletToRemoveBoxes().getPalletID(), pallet.getPalletID());

                        int removed = partial ? valueOrZero(map.getQuantityToRemove()) : pallet.getExpectedBoxCount();

                        insertAllocation(connection, runId, pallet.getPalletID(), removed, partial);

                        markBoxesUsedFromPallet(connection, runId,  pallet.getPalletID(), removed);
                    }
                }
                if (byBoxes) {
                    for (StockBox box : map.getBoxes()) {
                        insertUsedBox(connection, runId, box);
                    }
                }
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IOException("Erro ao baixar no espelho: "
                    + e.getMessage(), e);
        }
    }

    private void markBoxesUsedFromPallet(Connection connection, long runId, String palletId, int removed) throws SQLException {
        String sql = """
            INSERT OR IGNORE INTO used_box (box_id, pallet_id, run_id, used_at)
            SELECT box_id, pallet_id, ?, datetime('now') FROM box
            WHERE pallet_id = ?
              AND snapshot_id = (SELECT MAX(id) FROM snapshot)
              AND box_id NOT IN (SELECT box_id FROM used_box)
            ORDER BY days_to_expire ASC
            LIMIT ?
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, runId);
            statement.setString(2, palletId);
            statement.setInt(3, removed);
            statement.executeUpdate();
        }
    }

    private long insertRun(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO picking_run (created_at, mode, result) "
                        + "VALUES (?, 'BANCO', 'OK')",
                Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, LocalDateTime.now().toString());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void insertAllocation(Connection connection, long runId,
                                  String palletId, int removed,
                                  boolean partial) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO allocation_line (run_id, pallet_id, "
                        + "boxes_removed, partial) VALUES (?, ?, ?, ?)")) {
            statement.setLong(1, runId);
            statement.setString(2, palletId);
            statement.setInt(3, removed);
            statement.setInt(4, partial ? 1 : 0);
            statement.executeUpdate();
        }
    }

    private void insertUsedBox(Connection connection, long runId,
                               StockBox box) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR IGNORE INTO used_box (box_id, pallet_id, "
                        + "run_id, used_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, box.getProductId());
            statement.setString(2, box.palletId);
            statement.setLong(3, runId);
            statement.setString(4, LocalDateTime.now().toString());
            statement.executeUpdate();
        }
    }

    private boolean sameId(String a, String b) {
        return a != null && b != null && a.trim().equals(b.trim());
    }

    private int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }
}