package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.domain.model.warehouse.AccessProfile;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;
import com.allancleitonppma.sscagent.infrastructure.config.JsonWarehouseLayoutRepository;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Configuração de endereços: câmaras e ruas de um lado,
 * pesos de acesso do outro. Salva nos arquivos da pasta
 * Data que o resto do sistema já lê.
 */
public class AddressConfigController {
    private final List<Integer> levels = new ArrayList<>();
    private final List<String> depths = new ArrayList<>();


    public static class ChamberRow {
        private final StringProperty code = new SimpleStringProperty();
        private final StringProperty name = new SimpleStringProperty();
        private final StringProperty streets = new SimpleStringProperty();

        public ChamberRow(String code, String name, String streets) {
            this.code.set(code);
            this.name.set(name);
            this.streets.set(streets);
        }

        public StringProperty codeProperty() {
            return code;
        }

        public StringProperty nameProperty() {
            return name;
        }

        public StringProperty streetsProperty() {
            return streets;
        }
    }

    @FXML
    private TableView<ChamberRow> chambersTable;

    @FXML
    private TableColumn<ChamberRow, String> codeColumn;

    @FXML
    private TableColumn<ChamberRow, String> nameColumn;

    @FXML
    private TableColumn<ChamberRow, String> streetsColumn;

    @FXML
    private GridPane weightsGrid;

    @FXML
    private Label errorLabel;

    private final JsonWarehouseLayoutRepository repository =
            new JsonWarehouseLayoutRepository();
    private final Map<String, TextField> weightFields = new HashMap<>();
    private boolean saved;

    public boolean saved() {
        return saved;
    }

    @FXML
    public void initialize() {
        codeColumn.setCellValueFactory(cell -> cell.getValue().codeProperty());
        nameColumn.setCellValueFactory(cell -> cell.getValue().nameProperty());
        streetsColumn.setCellValueFactory(
                cell -> cell.getValue().streetsProperty());
        codeColumn.setCellFactory(TextFieldTableCell.forTableColumn());
        nameColumn.setCellFactory(TextFieldTableCell.forTableColumn());
        streetsColumn.setCellFactory(TextFieldTableCell.forTableColumn());

        try {
            WarehouseLayout layout = repository.loadLayout();
            chambersTable.setItems(FXCollections.observableArrayList(
                    layout.chambers().stream()
                            .map(chamber -> new ChamberRow(
                                    chamber.code(), chamber.name(),
                                    String.valueOf(chamber.streetCount())))
                            .toList()));

            AccessProfile profile = repository.loadAccessProfile();
            levels.addAll(profile.levels());
            depths.addAll(profile.depths());
            buildWeightsGrid(profile.weights());

        } catch (Exception e) {
            errorLabel.setText("Erro ao carregar configuração: "
                    + e.getMessage());
        }
    }

    private void buildWeightsGrid(Map<String, Integer> values) {
        weightsGrid.getChildren().clear();
        weightFields.clear();
        for (int column = 0; column < depths.size(); column++) {
            Label axis = new Label(depths.get(column));
            axis.getStyleClass().add("config-axis");
            weightsGrid.add(axis, column + 1, 0);
        }
        for (int row = 0; row < levels.size(); row++) {
            int level = levels.get(row);
            Label axis = new Label(String.valueOf(level));
            axis.getStyleClass().add("config-axis");
            weightsGrid.add(axis, 0, row + 1);
            for (int column = 0; column < depths.size(); column++) {
                String position = String.format("%02d%s",
                        level, depths.get(column));
                TextField field = new TextField(String.valueOf(
                        values.getOrDefault(position, 0)));
                field.setPrefWidth(56);
                weightFields.put(position, field);
                weightsGrid.add(field, column + 1, row + 1);
            }
        }
    }

    private Map<String, Integer> currentWeights() {
        Map<String, Integer> values = new HashMap<>();
        weightFields.forEach((position, field) -> {
            try {
                values.put(position,
                        Integer.parseInt(field.getText().trim()));
            } catch (NumberFormatException ignored) {
                values.put(position, 0);
            }
        });
        return values;
    }

    @FXML
    public void onAddChamberAction() {
        chambersTable.getItems().add(new ChamberRow("CAM", "Câmara", "1"));
    }

    @FXML
    public void onRemoveChamberAction() {
        ChamberRow selected =
                chambersTable.getSelectionModel().getSelectedItem();
        if (selected != null) {
            chambersTable.getItems().remove(selected);
        }
    }

    @FXML
    public void onSaveAction() {
        try {
            List<WarehouseLayout.ChamberLayout> chambers = new ArrayList<>();
            for (ChamberRow row : chambersTable.getItems()) {
                chambers.add(new WarehouseLayout.ChamberLayout(
                        row.codeProperty().get().trim(),
                        row.nameProperty().get().trim(),
                        Integer.parseInt(
                                row.streetsProperty().get().trim())));
            }
            Map<String, Integer> weights = new HashMap<>();
            weights.put("XXX", 0);
            for (Map.Entry<String, TextField> entry
                    : weightFields.entrySet()) {
                weights.put(entry.getKey(), Integer.parseInt(
                        entry.getValue().getText().trim()));
            }
            repository.saveLayout(new WarehouseLayout(chambers));
            repository.saveAccessProfile(new AccessProfile(weights));
            saved = true;
            close();
        } catch (Exception e) {
            errorLabel.setText("Não salvou: " + e.getMessage());
        }
    }

    @FXML
    public void onCancelAction() {
        close();
    }

    private void close() {
        Stage stage = (Stage) chambersTable.getScene().getWindow();
        stage.close();
    }

    @FXML
    public void onAddLevelAction() {
        int next = levels.stream().mapToInt(Integer::intValue)
                .max().orElse(0) + 1;
        levels.add(0, next);
        buildWeightsGrid(currentWeights());

        resizeWindow();
    }

    @FXML
    public void onRemoveLevelAction() {
        if (levels.size() > 1) {
            levels.remove(0);
            buildWeightsGrid(currentWeights());
            resizeWindow();
        }
    }

    @FXML
    public void onAddDepthAction() {
        char next = (char) ('A' + depths.size());
        if (next <= 'Z') {
            depths.add(String.valueOf(next));
            buildWeightsGrid(currentWeights());
            resizeWindow();
        }

    }

    @FXML
    public void onRemoveDepthAction() {
        if (depths.size() > 1) {
            depths.remove(depths.size() - 1);
            buildWeightsGrid(currentWeights());
            resizeWindow();
        }

    }

    private void resizeWindow() {
        javafx.application.Platform.runLater(() -> {
            Stage stage = (Stage) chambersTable.getScene().getWindow();
            stage.sizeToScene();
        });
    }
}