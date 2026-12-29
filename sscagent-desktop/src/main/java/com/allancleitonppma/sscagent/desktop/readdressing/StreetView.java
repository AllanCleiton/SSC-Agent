package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.application.model.ReaddressingSession;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * Uma rua da câmara em grade: profundidades nas colunas,
 * níveis nas linhas, do mais alto para o chão.
 */
public class StreetView extends VBox {

    @FXML
    private Label streetLabel;

    @FXML
    private GridPane grid;

    private final java.util.Map<ChamberView.PositionKey, PositionCellView> cells = new java.util.HashMap<>();

    public StreetView() {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/gui/readdressing/StreetView.fxml"));
        loader.setRoot(this);
        loader.setController(this);
        try {
            loader.load();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Não foi possível carregar StreetView.fxml", e);
        }
    }

    public void show(
            int street,
            ReaddressingSession session,
            BiPredicate<ChamberView.PositionKey, ChamberView.PositionKey> dropHandler,
            BiConsumer<ChamberView.PositionKey, Boolean> clickHandler)
    {

        ChamberView view = session.view();
        streetLabel.setText(String.format("R%02d", street));
        grid.getChildren().clear();
        cells.clear();

        List<String> depths = view.accessProfile().depths();
        List<Integer> levels = view.accessProfile().levels();

        for (int column = 0; column < depths.size(); column++) {
            Label header = new Label(depths.get(column));
            header.getStyleClass().add("street-depth");
            grid.add(header, column + 1, 0);
        }

        for (int row = 0; row < levels.size(); row++) {
            int level = levels.get(row);
            Label levelLabel = new Label(String.valueOf(level));
            levelLabel.getStyleClass().add("street-level");
            grid.add(levelLabel, 0, row + 1);

            for (int column = 0; column < depths.size(); column++) {
                String depth = depths.get(column);
                PositionCellView cell = new PositionCellView();
                ChamberView.PositionKey key = new ChamberView.PositionKey(street, level, depth);
                cell.show(key, session.palletsAt(key));
                cell.markMoved(session.movedPositions().contains(key));
                cell.setDropHandler(dropHandler);
                cell.setClickHandler(clickHandler);
                cell.markSuspended(session.suspendedPositions().contains(key));
                grid.add(cell, column + 1, row + 1);

                cells.put(key, cell);
            }
        }
    }

    public PositionCellView cell(ChamberView.PositionKey key) {
        return cells.get(key);
    }
}