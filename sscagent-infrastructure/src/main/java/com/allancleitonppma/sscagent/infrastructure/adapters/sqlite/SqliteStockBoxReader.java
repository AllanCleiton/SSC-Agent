package com.allancleitonppma.sscagent.infrastructure.adapters.sqlite;

import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.infrastructure.Utils.DefaultAddressParser;
import com.allancleitonppma.sscagent.infrastructure.config.AddressProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.dto.AddressPattern;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SqliteStockBoxReader implements StockBoxReader {

    private final MirrorDatabase database;
    private final Map<String, Integer> addressProfile;

    public SqliteStockBoxReader(MirrorDatabase database) throws IOException {
        this.database = database;
        this.addressProfile = new AddressProfileLoader()
                .load(Path.of("Data", "addressProfile.yaml"))
                .getAddressProfile();
    }

    @Override
    public StockBox StockBoxLoad(String idProduct) throws IOException {
        List<StockBox> boxes = StockBoxLoadAll(idProduct);
        return boxes.isEmpty() ? null : boxes.get(0);
    }

    @Override
    public List<StockBox> StockBoxLoadAll(String idProduct)
            throws IOException {
        return query("AND b.sankhya_id = ?", idProduct);
    }

    @Override
    public List<StockBox> loadAllForPallet(String idPallet)
            throws IOException {
        return query("AND b.pallet_id = ?", idPallet);
    }

    public List<StockBox> loadAllBoxes() throws IOException {
        return query("", null);
    }

    private List<StockBox> query(String filter, String value)
            throws IOException {
        String sql = """
                SELECT b.box_id, b.pallet_id, b.sankhya_id,
                       b.integration_code, b.address, b.days_to_expire,
                       b.expiration_date, b.packages, b.weight, b.production_date
                FROM box b
                WHERE b.snapshot_id = (SELECT MAX(id) FROM snapshot)
                  AND b.box_id NOT IN (SELECT box_id FROM used_box)
                """ + filter;
        List<StockBox> boxes = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {
            if (value != null) {
                statement.setString(1, value);
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    StockBox box = new StockBox();
                    box.productId = result.getString("box_id");
                    box.palletId = result.getString("pallet_id");
                    box.SankhyaId = parseLong(result.getString("sankhya_id"));
                    box.integrationCode = parseLong(result.getString("integration_code"));
                    box.productCode = result.getString("sankhya_id");
                    box.address = new DefaultAddressParser(new AddressPattern("CAM", "R", "A"), addressProfile).parse(result.getString("address"));
                    box.daysToExpiry = getInteger(result, "days_to_expire");
                    String expiration = result.getString("expiration_date");
                    box.expirationDate = expiration == null ? null : LocalDate.parse(expiration);
                    box.packages = getInteger(result, "packages");
                    box.NetWeight = getDouble(result, "weight");

                    String production = result.getString("production_date");
                    box.productionDate = production == null ? null : LocalDate.parse(production);

                    boxes.add(box);

                }
            }
        } catch (SQLException e) {
            throw new IOException("Erro ao ler caixas do espelho: "
                    + e.getMessage(), e);
        }
        return boxes;
    }

    private Long parseLong(String value) {
        try {
            return value == null ? null : Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer getInteger(ResultSet result, String column)
            throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }

    private Double getDouble(ResultSet result, String column)
            throws SQLException {
        double value = result.getDouble(column);
        return result.wasNull() ? null : value;
    }
}