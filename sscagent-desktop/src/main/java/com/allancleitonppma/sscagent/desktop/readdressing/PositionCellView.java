package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.List;

import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate ;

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
    private BiPredicate<ChamberView.PositionKey, ChamberView.PositionKey> dropHandler;
    private ChamberView.PositionKey currentKey;
    private java.util.List<Pallet> currentPallets = java.util.List.of();

    /** Avisa o clique na célula: posição e se o Ctrl estava apertado. */
    private BiConsumer<ChamberView.PositionKey, Boolean> clickHandler;

    public PositionCellView() {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/readdressing/PositionCell.fxml"));

        loader.setRoot(this);

        loader.setController(this);

        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível carregar PositionCell.fxml", e);
        }

        installDragAndDrop();

        setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                showPalletDetails();
            } else if (clickHandler != null) {
                clickHandler.accept(key, event.isControlDown());
            }
        });
    }

    public void show(ChamberView.PositionKey key, List<Pallet> pallets) {
        this.key = key;
        this.pallets = pallets;
        this.currentKey = key;
        this.currentPallets = pallets;

        positionLabel.setText(key.level() + key.depth());

        setCursor(pallets.size() == 1 ? javafx.scene.Cursor.HAND : javafx.scene.Cursor.DEFAULT);

        getStyleClass().removeAll("position-empty", "position-occupied", "position-conflict");

        if (pallets.isEmpty()) {
            productLabel.setText("");
            detailLabel.setText("");
            getStyleClass().add("position-empty");
        } else if (pallets.size() == 1) {
            Pallet pallet = pallets.getFirst();
            productLabel.setText(pallet.getProductCode());
            detailLabel.setText(pallet.getExpectedBoxCount() + " cx · " + pallet.getDaysToExpire() + "d");
            getStyleClass().add("position-occupied");
        } else {
            productLabel.setText(pallets.size() + " paletes");
            detailLabel.setText("conflito");
            getStyleClass().add("position-conflict");
        }
    }

    public void setDropHandler(
            BiPredicate <ChamberView.PositionKey,
                    ChamberView.PositionKey> dropHandler) {
        this.dropHandler = dropHandler;
    }

    public void markMoved(boolean moved) {
        getStyleClass().remove("position-moved");
        if (moved) {
            getStyleClass().add("position-moved");
        }
    }

    public void setClickHandler(
            java.util.function.BiConsumer<ChamberView.PositionKey, Boolean> clickHandler) {
        this.clickHandler = clickHandler;
    }

    /** Destaque de palete suspenso pelo Ctrl+clique. */
    public void markSuspended(boolean suspended) {
        getStyleClass().remove("position-suspended");
        if (suspended) {
            getStyleClass().add("position-suspended");
        }
    }

    private void installDragAndDrop() {
        setOnDragDetected(event -> {
            if (pallets.size() != 1) {
                return;
            }
            Dragboard dragboard = startDragAndDrop(TransferMode.MOVE);
            ClipboardContent content = new ClipboardContent();
            content.putString(key.street() + "," + key.level()
                    + "," + key.depth());
            dragboard.setContent(content);
            event.consume();
        });

        setOnDragOver(event -> {
            if (event.getGestureSource() != this
                    && event.getDragboard().hasString()) {
                event.acceptTransferModes(TransferMode.MOVE);
            }
            event.consume();
        });

        setOnDragDropped(event -> {
            String[] parts = event.getDragboard().getString().split(",");
            ChamberView.PositionKey from = new ChamberView.PositionKey(
                    Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),
                    parts[2]);
            boolean done = dropHandler != null
                    && dropHandler.test(from, key);
            event.setDropCompleted(done);
            event.consume();
        });
    }

    public ChamberView.PositionKey key() {
        return key;
    }

    public List<Pallet> pallets() {
        return pallets;
    }


    /**
     * TODO: aqui vai nascer a funcionalidade de detalhes do
     * palete — caixas, validades, lotes e o que mais o
     * estoquista precisar ver sem sair da grade.
     * Por enquanto, só um aviso com o resumo da posição.
     */
    private void showPalletDetails() {
        StringBuilder text = new StringBuilder();
        text.append("Posição ")
                .append(currentKey.level()).append(currentKey.depth())
                .append(" da rua ").append(currentKey.street())
                .append("\n\n");
        if (currentPallets.isEmpty()) {
            text.append("Posição vazia.");
        } else {
            for (Pallet pallet : currentPallets) {
                text.append("Palete ").append(pallet.getPalletID())
                        .append(" · produto ").append(pallet.getProductCode())
                        .append(" · ").append(pallet.getExpectedBoxCount())
                        .append(" cx · ").append(pallet.getDaysToExpire())
                        .append("d a vencer\n");
            }
        }

        javafx.scene.control.Alert alert =
                new javafx.scene.control.Alert(
                        javafx.scene.control.Alert.AlertType.INFORMATION);
        alert.setTitle("Detalhes do palete");
        alert.setHeaderText(null);
        alert.setContentText(text.toString());
        alert.showAndWait();
    }
}