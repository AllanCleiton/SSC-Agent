package com.allancleitonppma.sscagent.infrastructure.adapters.sqlite;

import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.Utils.DefaultAddressParser;
import com.allancleitonppma.sscagent.infrastructure.config.AddressProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.dto.AddressPattern;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SqlitePalletReader implements PalletReader {

    private final MirrorDatabase database;
    private final Map<String, Integer> addressProfile;

    public SqlitePalletReader(MirrorDatabase database) throws IOException {
        this.database = database;
        this.addressProfile = new AddressProfileLoader()
                .load(Path.of("Data", "addressProfile.yaml"))
                .getAddressProfile();
    }

    @Override
    public Pallet palletLoad(String id) throws IOException {
        String normalized = id == null ? null : id.replaceAll("\\D", "");
        List<Pallet> pallets = query("WHERE p.pallet_id = ?", normalized);

        return pallets.isEmpty() ? null : pallets.getFirst();
    }

    @Override
    public List<Pallet> palletLoadAll(String code) throws IOException {
        return query("WHERE p.product_code = ?", code);
    }

    @Override
    public List<Pallet> palletLoadAll() throws IOException {
        return query("", null);
    }

    private List<Pallet> query(String filter, String value)
            throws IOException {
        String sql = """
                SELECT p.pallet_id, p.product_code, p.sankhya_id,
                       p.address, p.days_to_expire,
                       p.total_boxes - COALESCE((
                           SELECT SUM(a.boxes_removed)
                           FROM allocation_line a
                           WHERE a.pallet_id = p.pallet_id), 0)
                           AS remaining_boxes
                FROM pallet p
                WHERE p.snapshot_id = (SELECT MAX(id) FROM snapshot)
                """ + filter.replace("WHERE", "AND");
        List<Pallet> pallets = new ArrayList<>();
        try (Connection connection = database.open();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {
            if (value != null) {
                statement.setString(1, value);
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    int remaining = result.getInt("remaining_boxes");
                    if (remaining <= 0) {
                        continue;
                    }
                    Pallet pallet = new Pallet();
                    pallet.setPalletID(result.getString("pallet_id"));
                    pallet.setProductCode(result.getString("product_code"));
                    pallet.setSankhyaId(result.getString("sankhya_id"));
                    pallet.setExpectedBoxCount(remaining);
                    pallet.setDaysToExpire(result.getInt("days_to_expire"));
                    pallet.setAddress(new DefaultAddressParser(
                            new AddressPattern("CAM", "R", "A"),
                            addressProfile)
                            .parse(result.getString("address")));
                    pallets.add(pallet);
                }
            }
        } catch (SQLException e) {
            throw new IOException("Erro ao ler paletes do espelho: "
                    + e.getMessage(), e);
        }
        return pallets;
    }
}