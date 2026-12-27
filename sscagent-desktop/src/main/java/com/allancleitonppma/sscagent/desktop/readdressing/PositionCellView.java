package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.List;

/**
 * Célula de uma posição na grade de reendereçamento.
 * Mostra a posição, o produto e caixas/dias do palete.
 */
public class PositionCellView extends VBox {

    @FXML
    private Label positionLabel;

    @FXML
    private Label productLabel;

    @FXML
    private Label detailLabel;

    private ChamberView.PositionKey key;
    private List<Pallet> pallets = List.of();

    public PositionCellView() {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/gui/readdressing/PositionCell.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Não foi possível carregar PositionCell.fxml", e);
        }
    }

    public void show(ChamberView.PositionKey key, List<Pallet> pallets) {
        this.key = key;
        this.pallets = pallets;
        positionLabel.setText(key.level() + key.depth());

        getStyleClass().removeAll("position-empty",
                "position-occupied", "position-conflict");

        if (pallets.isEmpty()) {
            productLabel.setText("");
            detailLabel.setText("");
            getStyleClass().add("position-empty");
        } else if (pallets.size() == 1) {
            Pallet pallet = pallets.getFirst();
            productLabel.setText(pallet.getProductCode());
            detailLabel.setText(pallet.getExpectedBoxCount() + " cx · "
                    + pallet.getDaysToExpire() + "d");
            getStyleClass().add("position-occupied");
        } else {
            productLabel.setText(pallets.size() + " paletes");
            detailLabel.setText("conflito");
            getStyleClass().add("position-conflict");
        }
    }

    public ChamberView.PositionKey key() {
        return key;
    }

    public List<Pallet> pallets() {
        return pallets;
    }
}