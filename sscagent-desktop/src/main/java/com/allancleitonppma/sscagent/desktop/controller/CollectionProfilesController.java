
package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.infrastructure.config.CollectionProfileLoader;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;

import javafx.util.StringConverter;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;

public class CollectionProfilesController {

    @FXML private ListView<CollectionProfile> lvProfiles;

    @FXML private TextField txtId;
    @FXML private TextField txtDescription;
    @FXML private TextField txtProduct;

    @FXML private TextField txtRetailNumerator;
    @FXML private TextField txtRetailDenominator;
    @FXML private TextField txtWholesaleNumerator;
    @FXML private TextField txtWholesaleDenominator;

    @FXML private TextField txtMaxMovement;
    @FXML private TextField txtStreetChangePercent;
    @FXML private TextField txtWholesaleMinBoxes;
    @FXML private TextField txtWholesaleMinPercent;

    @FXML private RadioButton rbIndividualBoxes;
    @FXML private RadioButton rbPallet;

    @FXML private ComboBox<CollectionProfile.ActivationMode> cmbActivationMode;

    @FXML private ListView<Condition> lvTriggers;
    @FXML private ComboBox<ConditionType> cmbTriggerType;
    @FXML private ComboBox<ComparisonOperator> cmbTriggerOperator;
    @FXML private TextField txtTriggerValue;

    @FXML private Label lblStatus;

    private final ObservableList<CollectionProfile> profiles =
            FXCollections.observableArrayList();

    private final ObservableList<Condition> triggers =
            FXCollections.observableArrayList();

    private String editingProfileId;
    private boolean loadingForm;
    private boolean dirty;

    @FXML
    public void initialize() {
        lvProfiles.setItems(profiles);
        lvTriggers.setItems(triggers);

        cmbActivationMode.setItems(
                FXCollections.observableArrayList(
                        CollectionProfile.ActivationMode.values()));

        cmbTriggerType.setItems(
                FXCollections.observableArrayList(ConditionType.values()));

        cmbTriggerOperator.setItems(
                FXCollections.observableArrayList(ComparisonOperator.values()));

        cmbTriggerOperator.setConverter(new StringConverter<>() {
            @Override
            public String toString(ComparisonOperator operator) {
                return operator == null ? "" : operator.getSymbol();
            }

            @Override
            public ComparisonOperator fromString(String value) {
                for (ComparisonOperator operator : ComparisonOperator.values()) {
                    if (operator.getSymbol().equals(value)) {
                        return operator;
                    }
                }
                return null;
            }
        });

        lvProfiles.setCellFactory(list -> new ListCell<>() {

            {
                setWrapText(true);
                setPrefWidth(0);
            }

            @Override
            protected void updateItem(CollectionProfile profile, boolean empty) {
                super.updateItem(profile, empty);

                if (empty || profile == null) {
                    setText(null);
                } else {
                    String identification = profile.getProduct()
                            + "  |  " + profile.getId();

                    String description = profile.getDescription();

                    if (description == null || description.isBlank()) {
                        setText(identification);
                    } else {
                        setText(identification + "\n" + description);
                    }
                }
            }
        });

        lvTriggers.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Condition condition, boolean empty) {
                super.updateItem(condition, empty);

                if (empty || condition == null) {
                    setText(null);
                } else {
                    setText(condition.getType() + " "
                            + condition.getOperator().getSymbol() + " "
                            + condition.getValue());
                }
            }
        });

        lvProfiles.getSelectionModel().selectedItemProperty()
                .addListener((obs, oldValue, newValue) -> {
                    if (newValue != null) {
                        showProfile(newValue);
                    }
                });

        cmbActivationMode.valueProperty()
                .addListener((obs, oldValue, newValue) -> updateTriggerControls());

        configureDirtyListeners();
        loadInitialData();
    }

    private void configureDirtyListeners() {
        txtId.textProperty().addListener((o, a, b) -> markDirty());
        txtDescription.textProperty().addListener((o, a, b) -> markDirty());
        txtProduct.textProperty().addListener((o, a, b) -> markDirty());

        txtRetailNumerator.textProperty().addListener((o, a, b) -> markDirty());
        txtRetailDenominator.textProperty().addListener((o, a, b) -> markDirty());
        txtWholesaleNumerator.textProperty().addListener((o, a, b) -> markDirty());
        txtWholesaleDenominator.textProperty().addListener((o, a, b) -> markDirty());

        txtMaxMovement.textProperty().addListener((o, a, b) -> markDirty());
        txtStreetChangePercent.textProperty().addListener((o, a, b) -> markDirty());
        txtWholesaleMinBoxes.textProperty().addListener((o, a, b) -> markDirty());
        txtWholesaleMinPercent.textProperty().addListener((o, a, b) -> markDirty());

        rbIndividualBoxes.selectedProperty().addListener((o, a, b) -> markDirty());
        rbPallet.selectedProperty().addListener((o, a, b) -> markDirty());

        cmbActivationMode.valueProperty().addListener((o, a, b) -> markDirty());

        triggers.addListener((javafx.collections.ListChangeListener<Condition>)
                change -> markDirty());
    }

    private void markDirty() {
        if (!loadingForm) {
            dirty = true;
            updateStatus();
        }
    }

    private void updateStatus() {
        if (lblStatus != null) {
            lblStatus.setText(dirty
                    ? "Existem alterações não salvas."
                    : "Todas as alterações estão salvas.");
        }
    }

    private void loadInitialData() {
        try {
            profiles.setAll(CollectionProfileLoader.loadDefault());
            dirty = false;
            updateStatus();
        } catch (IOException e) {
            showError("Não foi possível carregar os perfis de coleta.", e);
        }
    }

    private void showProfile(CollectionProfile profile) {
        loadingForm = true;

        editingProfileId = profile.getId();

        txtId.setText(profile.getId());
        txtDescription.setText(profile.getDescription());
        txtProduct.setText(profile.getProduct());

        txtRetailNumerator.setText(
                String.valueOf(profile.getRetailMinValidityNumerator()));
        txtRetailDenominator.setText(
                String.valueOf(profile.getRetailMinValidityDenominator()));

        txtWholesaleNumerator.setText(
                String.valueOf(profile.getWholesaleMinValidityNumerator()));
        txtWholesaleDenominator.setText(
                String.valueOf(profile.getWholesaleMinValidityDenominator()));

        txtMaxMovement.setText(String.valueOf(profile.getMaxMovement()));
        txtStreetChangePercent.setText(
                String.valueOf(profile.getStreetChangePercent()));
        txtWholesaleMinBoxes.setText(
                String.valueOf(profile.getWholesaleMinBoxes()));
        txtWholesaleMinPercent.setText(
                String.valueOf(profile.getWholesaleMinPercent()));

        rbIndividualBoxes.setSelected(profile.isSearchByIndividualBoxes());
        rbPallet.setSelected(profile.isSearchByPallet());

        cmbActivationMode.setValue(profile.getActivationMode());

        triggers.setAll(profile.getTriggers());

        loadingForm = false;
        updateTriggerControls();
        updateStatus();
    }

    private void clearForm() {
        loadingForm = true;

        editingProfileId = null;

        txtId.clear();
        txtDescription.clear();
        txtProduct.clear();

        txtRetailNumerator.setText("1");
        txtRetailDenominator.setText("6");
        txtWholesaleNumerator.setText("3");
        txtWholesaleDenominator.setText("6");

        txtMaxMovement.setText("10");
        txtStreetChangePercent.setText("15");
        txtWholesaleMinBoxes.setText("5");
        txtWholesaleMinPercent.setText("10");

        rbIndividualBoxes.setSelected(true);
        rbPallet.setSelected(false);

        cmbActivationMode.setValue(
                CollectionProfile.ActivationMode.TRIGGER_MATCHES);

        triggers.clear();

        loadingForm = false;
        updateTriggerControls();
    }

    @FXML
    private void onNew() {
        lvProfiles.getSelectionModel().clearSelection();
        clearForm();
        markDirty();
    }

    @FXML
    private void onDelete() {
        CollectionProfile selected =
                lvProfiles.getSelectionModel().getSelectedItem();

        if (selected == null) {
            showWarning("Selecione um perfil para excluir.");
            return;
        }

        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle("Excluir perfil");
        confirmation.setHeaderText("Excluir o perfil " + selected.getId() + "?");
        confirmation.setContentText(
                "Essa alteração só será gravada no arquivo ao clicar em Salvar.");

        if (confirmation.showAndWait().orElse(ButtonType.CANCEL)
                != ButtonType.OK) {
            return;
        }

        profiles.remove(selected);
        lvProfiles.getSelectionModel().clearSelection();
        clearForm();
        markDirty();
    }

    @FXML
    private void onAddTrigger() {
        ConditionType type = cmbTriggerType.getValue();
        ComparisonOperator operator = cmbTriggerOperator.getValue();
        String rawValue = txtTriggerValue.getText();

        if (type == null || operator == null || rawValue == null
                || rawValue.isBlank()) {
            showWarning("Informe o tipo, o operador e o valor do gatilho.");
            return;
        }

        try {
            Object value;

            if (type == ConditionType.PAC || type == ConditionType.DIAS) {
                value = Integer.parseInt(rawValue.trim());
            } else {
                value = LocalDate.parse(rawValue.trim());
            }

            triggers.add(new Condition(type, operator, value));
            txtTriggerValue.clear();

        } catch (NumberFormatException e) {
            showWarning("Para PAC e DIAS, informe um número inteiro.");
        } catch (Exception e) {
            showWarning("Para PRO e VAL, informe uma data no formato yyyy-MM-dd.");
        }
    }

    @FXML
    private void onRemoveTrigger() {
        Condition selected =
                lvTriggers.getSelectionModel().getSelectedItem();

        if (selected != null) {
            triggers.remove(selected);
        }
    }

    private void updateTriggerControls() {
        boolean enabled = cmbActivationMode.getValue()
                == CollectionProfile.ActivationMode.TRIGGER_MATCHES;

        cmbTriggerType.setDisable(!enabled);
        cmbTriggerOperator.setDisable(!enabled);
        txtTriggerValue.setDisable(!enabled);
        lvTriggers.setDisable(!enabled);
    }

    @FXML
    private void onSave() {
        try {
            if (txtId.getText().isBlank()
                    && txtProduct.getText().isBlank()) {
                CollectionProfileLoader.save(
                        Path.of("Data", "collection-profiles.json"),
                        new ArrayList<>(profiles));
                dirty = false;
                updateStatus();
                return;
            }

            CollectionProfile profile = buildProfile();

            for (CollectionProfile existing : profiles) {
                boolean sameBeingEdited = editingProfileId != null
                        && existing.getId().equals(editingProfileId);

                if (!sameBeingEdited
                        && existing.getId().equals(profile.getId())) {
                    showWarning("Já existe um perfil com esse ID.");
                    return;
                }

                if (!sameBeingEdited
                        && existing.getProduct().equals(profile.getProduct())) {
                    showWarning("Já existe um perfil cadastrado para esse produto.");
                    return;
                }
            }

            if (editingProfileId == null) {
                profiles.add(profile);
            } else {
                int index = -1;

                for (int i = 0; i < profiles.size(); i++) {
                    if (profiles.get(i).getId().equals(editingProfileId)) {
                        index = i;
                        break;
                    }
                }

                if (index >= 0) {
                    profiles.set(index, profile);
                } else {
                    profiles.add(profile);
                }
            }

            CollectionProfileLoader.save(
                    Path.of("Data", "collection-profiles.json"),
                    new ArrayList<>(profiles));

            editingProfileId = profile.getId();
            dirty = false;

            lvProfiles.refresh();
            lvProfiles.getSelectionModel().select(profile);
            showProfile(profile);
            dirty = false;
            updateStatus();

        } catch (NumberFormatException e) {
            showWarning("Confira os campos numéricos. Há um valor inválido.");
        } catch (IllegalArgumentException e) {
            showWarning(e.getMessage());
        } catch (IOException e) {
            showError("Não foi possível salvar os perfis.", e);
        }
    }

    private CollectionProfile buildProfile() {
        CollectionProfile.ActivationMode activationMode =
                cmbActivationMode.getValue();

        if (activationMode == null) {
            throw new IllegalArgumentException("Selecione o modo de ativação.");
        }

        return new CollectionProfile(
                required(txtId, "ID"),
                txtDescription.getText(),
                required(txtProduct, "Produto"),

                Integer.parseInt(txtRetailNumerator.getText().trim()),
                Integer.parseInt(txtRetailDenominator.getText().trim()),

                Integer.parseInt(txtWholesaleNumerator.getText().trim()),
                Integer.parseInt(txtWholesaleDenominator.getText().trim()),

                Integer.parseInt(txtMaxMovement.getText().trim()),
                Integer.parseInt(txtStreetChangePercent.getText().trim()),

                Integer.parseInt(txtWholesaleMinBoxes.getText().trim()),
                Double.parseDouble(
                        txtWholesaleMinPercent.getText().trim().replace(",", ".")),

                rbIndividualBoxes.isSelected(),
                rbPallet.isSelected(),

                activationMode,
                new ArrayList<>(triggers)
        );
    }

    private String required(TextField field, String name) {
        String value = field.getText();

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " é obrigatório.");
        }

        return value.trim();
    }

    @FXML
    private void onReload() {
        if (dirty) {
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
            confirmation.setTitle("Recarregar perfis");
            confirmation.setHeaderText("Descartar as alterações não salvas?");
            confirmation.setContentText(
                    "Os dados serão carregados novamente do arquivo JSON.");

            if (confirmation.showAndWait().orElse(ButtonType.CANCEL)
                    != ButtonType.OK) {
                return;
            }
        }

        try {
            profiles.setAll(CollectionProfileLoader.loadDefault());
            lvProfiles.getSelectionModel().clearSelection();
            clearForm();

            dirty = false;
            updateStatus();

        } catch (IOException e) {
            showError("Não foi possível recarregar os perfis.", e);
        }
    }

    private void showWarning(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("Atenção");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String message, Exception exception) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Erro");
        alert.setHeaderText(message);
        alert.setContentText(exception.getMessage());
        alert.showAndWait();

        if (lblStatus != null) {
            lblStatus.setText("Erro: " + exception.getMessage());
        }
    }
}
