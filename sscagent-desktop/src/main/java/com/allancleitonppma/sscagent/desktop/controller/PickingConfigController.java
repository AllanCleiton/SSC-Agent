
package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.infrastructure.config.PickingConfigLoader;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

public class PickingConfigController {

    @FXML private TextField txtMaxMovement;
    @FXML private TextField txtStreetChangePercent;

    @FXML private TextField txtWholesaleMinBoxes;
    @FXML private TextField txtWholesaleMinPercent;

    @FXML private TextField txtRetailNumerator;
    @FXML private TextField txtRetailDenominator;

    @FXML private TextField txtWholesaleNumerator;
    @FXML private TextField txtWholesaleDenominator;

    @FXML private Label lblStatus;

    private PickingConfig originalConfig;
    private boolean dirty;

    @FXML
    private void initialize() {

        configureDirtyTracking();

        loadInitialData();
    }

    private void configureDirtyTracking() {

        txtMaxMovement.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtStreetChangePercent.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtWholesaleMinBoxes.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtWholesaleMinPercent.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtRetailNumerator.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtRetailDenominator.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtWholesaleNumerator.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );

        txtWholesaleDenominator.textProperty().addListener(
                (obs, oldValue, newValue) -> markDirty()
        );
    }

    private void markDirty() {

        if (originalConfig == null) {
            return;
        }

        dirty = true;
        setStatus("Existem alterações não salvas.");
    }

    private void loadInitialData() {

        try {
            PickingConfig config = PickingConfigLoader.loadDefault();

            originalConfig = config;

            showConfig(config);

            dirty = false;

            setStatus("Configuração carregada do arquivo JSON.");

        } catch (IOException | RuntimeException e) {

            originalConfig = null;

            showError(
                    "Erro ao carregar configuração",
                    e.getMessage()
            );

            setStatus("Falha ao carregar picking-config.json.");
        }
    }

    private void showConfig(PickingConfig config) {

        txtMaxMovement.setText(
                String.valueOf(config.getMaxMovement())
        );

        txtStreetChangePercent.setText(
                String.valueOf(config.getStreetChangePercent())
        );

        txtWholesaleMinBoxes.setText(
                String.valueOf(config.getWholesaleMinBoxes())
        );

        txtWholesaleMinPercent.setText(
                String.valueOf(config.getWholesaleMinPercent())
        );

        txtRetailNumerator.setText(
                String.valueOf(config.getRetailMinValidityNumerator())
        );

        txtRetailDenominator.setText(
                String.valueOf(config.getRetailMinValidityDenominator())
        );

        txtWholesaleNumerator.setText(
                String.valueOf(config.getWholesaleMinValidityNumerator())
        );

        txtWholesaleDenominator.setText(
                String.valueOf(config.getWholesaleMinValidityDenominator())
        );
    }

    private PickingConfig buildConfig() {

        int maxMovement = parseInteger(
                txtMaxMovement, "Máximo de movimentações"
        );

        int streetChangePercent = parseInteger(
                txtStreetChangePercent, "Percentual para troca de rua"
        );

        int wholesaleMinBoxes = parseInteger(
                txtWholesaleMinBoxes, "Quantidade mínima de caixas"
        );

        double wholesaleMinPercent = parseDecimal(
                txtWholesaleMinPercent, "Percentual mínimo do estoque"
        );

        int retailNumerator = parseInteger(
                txtRetailNumerator, "Numerador da validade do varejo"
        );

        int retailDenominator = parseInteger(
                txtRetailDenominator, "Denominador da validade do varejo"
        );

        int wholesaleNumerator = parseInteger(
                txtWholesaleNumerator, "Numerador da validade do atacado"
        );

        int wholesaleDenominator = parseInteger(
                txtWholesaleDenominator, "Denominador da validade do atacado"
        );

        return new PickingConfig(
                maxMovement,
                streetChangePercent,
                wholesaleMinBoxes,
                wholesaleMinPercent,
                retailNumerator,
                retailDenominator,
                wholesaleNumerator,
                wholesaleDenominator
        );
    }

    private int parseInteger(TextField field, String description) {

        String value = field.getText();

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Informe: " + description + "."
            );
        }

        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    description + " deve ser um número inteiro."
            );
        }
    }

    private double parseDecimal(TextField field, String description) {

        String value = field.getText();

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Informe: " + description + "."
            );
        }

        try {
            return Double.parseDouble(
                    value.trim().replace(",", ".")
            );
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    description + " deve ser um número válido."
            );
        }
    }

    @FXML
    private void onSave() {

        try {
            PickingConfig config = buildConfig();

            PickingConfigLoader.save(
                    Path.of("Data", "picking-config.json"),
                    config
            );

            originalConfig = config;
            dirty = false;

            setStatus(
                    "Configuração salva. Reinicie o sistema para aplicar as regras."
            );

        } catch (IllegalArgumentException e) {

            showWarning(e.getMessage());

        } catch (IOException | RuntimeException e) {

            showError(
                    "Erro ao salvar configuração",
                    e.getMessage()
            );

            setStatus(
                    "Falha ao salvar. Os valores editados continuam na tela."
            );
        }
    }

    @FXML
    private void onReload() {

        if (dirty) {

            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle("Descartar alterações");
            alert.setHeaderText("Existem alterações não salvas.");
            alert.setContentText(
                    "Deseja descartar as alterações e carregar novamente o JSON?"
            );

            Optional<javafx.scene.control.ButtonType> result =
                    alert.showAndWait();

            if (result.isEmpty()
                    || result.get() != javafx.scene.control.ButtonType.OK) {
                return;
            }
        }

        loadInitialData();
    }

    private void setStatus(String message) {
        lblStatus.setText(message);
    }

    private void showWarning(String message) {

        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Configuração inválida");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String title, String message) {

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
