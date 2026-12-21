package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.infrastructure.config.ClientConditionLoader;
import com.allancleitonppma.sscagent.infrastructure.config.ProductCategoryLoader;

import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tela de administração do cadastro ClientCondition.
 *
 * As alterações ficam em memória até o usuário acionar Salvar.
 *
 * As classes de domínio e os loaders existentes são utilizados
 * sem alterar seus contratos ou comportamentos.
 */
public class ClientConditionsController {

    private static final Path CLIENT_CONDITIONS_PATH =
            Path.of("Data", "client-conditions.json");

    @FXML private TableView<ClientCondition> tableClients;

    @FXML private TableColumn<ClientCondition, Number> colCustomerId;
    @FXML private TableColumn<ClientCondition, String> colSocialReason;
    @FXML private TableColumn<ClientCondition, String> colGeneralPercent;
    @FXML private TableColumn<ClientCondition, String> colConditionMode;

    @FXML private TextField txtCustomerId;
    @FXML private TextField txtSocialReason;
    @FXML private TextField txtGeneralPercent;

    @FXML private CheckBox chkConditionAll;

    @FXML private ComboBox<ProductCategory> comboCategory;
    @FXML private TextField txtCategoryPercent;

    @FXML private TableView<CategoryPercentRow> tableCategoryPercent;
    @FXML private TableColumn<CategoryPercentRow, String> colCategoryName;
    @FXML private TableColumn<CategoryPercentRow, Number> colCategoryPercent;

    @FXML private Label lblStatus;

    @FXML private Button btnApply;
    @FXML private Button btnRemoveCategory;
    @FXML private Button btnAddCategory;

    private final ObservableList<ClientCondition> conditions =
            FXCollections.observableArrayList();

    private final ObservableList<ProductCategory> categories =
            FXCollections.observableArrayList();

    private final ObservableList<CategoryPercentRow> categoryRows =
            FXCollections.observableArrayList();

    private ClientCondition selectedCondition;

    private boolean dirty;

    private Runnable onSaved;

    /**
     * Define uma ação de atualização para os consumidores
     * já carregados no desktop.
     */
    public void setOnSaved(Runnable onSaved) {
        this.onSaved = onSaved;
    }

    @FXML
    private void initialize() {

        configureTables();

        comboCategory.setItems(categories);

        comboCategory.setConverter(new StringConverter<>() {

            @Override
            public String toString(ProductCategory category) {
                return category == null
                        ? ""
                        : category.getCategoryName();
            }

            @Override
            public ProductCategory fromString(String value) {
                return categories.stream()
                        .filter(category ->
                                category.getCategoryName().equals(value))
                        .findFirst()
                        .orElse(null);
            }
        });

        tableCategoryPercent.setItems(categoryRows);

        chkConditionAll.selectedProperty().addListener(
                (obs, oldValue, newValue) -> updateCategoryControls()
        );

        tableClients.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldValue, newValue) -> {

                    if (newValue != null) {
                        showCondition(newValue);
                    }
                });

        loadInitialData();
    }

    private void configureTables() {

        colCustomerId.setCellValueFactory(cell ->
                new javafx.beans.property.SimpleLongProperty(
                        cell.getValue().getCustomerId()
                )
        );

        colSocialReason.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        nullSafe(cell.getValue().getSocialReason())
                )
        );

        colGeneralPercent.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        formatPercent(
                                cell.getValue().getShippingConditionAll()
                        )
                )
        );

        colConditionMode.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        Boolean.TRUE.equals(
                                cell.getValue().getConditionAll()
                        )
                                ? "Geral para todas"
                                : "Por categoria / geral"
                )
        );

        colCategoryName.setCellValueFactory(cell ->
                new SimpleStringProperty(
                        cell.getValue()
                                .getCategory()
                                .getCategoryName()
                )
        );

        colCategoryPercent.setCellValueFactory(cell ->
                new SimpleIntegerProperty(
                        cell.getValue().getPercent()
                )
        );

        tableClients.setItems(conditions);
    }

    private void loadInitialData() {

        try {

            categories.setAll(ProductCategoryLoader.loadDefault());

            conditions.setAll(ClientConditionLoader.loadDefault());

            dirty = false;

            setStatus("Dados carregados do arquivo JSON.");

            if (!conditions.isEmpty()) {

                tableClients.getSelectionModel().selectFirst();

            } else {

                clearForm();
            }

        } catch (IOException | RuntimeException e) {

            showError(
                    "Não foi possível carregar as condições dos clientes",
                    e.getMessage()
            );

            setStatus("Falha ao carregar os arquivos de dados.");
        }
    }

    @FXML
    private void onNew() {

        tableClients.getSelectionModel().clearSelection();

        selectedCondition = null;

        clearForm();

        setStatus(
                "Novo cadastro. Preencha os dados e clique em Aplicar."
        );
    }

    @FXML
    private void onApply() {

        try {

            long customerId = parseCustomerId();

            String socialReason = txtSocialReason.getText() == null
                    ? ""
                    : txtSocialReason.getText().trim();

            if (socialReason.isBlank()) {

                throw new IllegalArgumentException(
                        "Informe a razão social do cliente."
                );
            }

            ensureUniqueCustomerId(customerId);

            Integer generalPercent = parseOptionalPercent(
                    txtGeneralPercent.getText(),
                    "percentual geral"
            );

            ClientCondition updated = new ClientCondition(
                    customerId,
                    socialReason,
                    chkConditionAll.isSelected(),
                    generalPercent
            );

            for (CategoryPercentRow row : categoryRows) {

                updated.getShippingConditions().put(
                        row.getCategory(),
                        row.getPercent()
                );
            }

            if (selectedCondition == null) {

                conditions.add(updated);

                selectedCondition = updated;

            } else {

                int index = conditions.indexOf(selectedCondition);

                if (index < 0) {

                    conditions.add(updated);

                } else {

                    conditions.set(index, updated);
                }

                selectedCondition = updated;
            }

            dirty = true;

            tableClients.getSelectionModel().select(selectedCondition);

            showCondition(selectedCondition);

            setStatus(
                    "Alteração aplicada em memória. "
                            + "Clique em Salvar para gravar no JSON."
            );

        } catch (IllegalArgumentException e) {

            showWarning(
                    "Verifique os dados",
                    e.getMessage()
            );
        }
    }

    @FXML
    private void onDelete() {

        ClientCondition selected =
                tableClients.getSelectionModel().getSelectedItem();

        if (selected == null) {

            showWarning(
                    "Nenhum cliente selecionado",
                    "Selecione um cliente na lista para excluir."
            );

            return;
        }

        Alert confirmation =
                new Alert(Alert.AlertType.CONFIRMATION);

        confirmation.setTitle("Excluir condição de cliente");

        confirmation.setHeaderText(
                "Excluir o cadastro selecionado?"
        );

        confirmation.setContentText(
                selected.getCustomerId()
                        + " - "
                        + selected.getSocialReason()
        );

        if (confirmation.showAndWait()
                .orElse(javafx.scene.control.ButtonType.CANCEL)
                == javafx.scene.control.ButtonType.OK) {

            conditions.remove(selected);

            selectedCondition = null;

            clearForm();

            dirty = true;

            setStatus(
                    "Cadastro removido da lista em memória. "
                            + "Clique em Salvar para confirmar."
            );
        }
    }

    @FXML
    private void onSave() {

        try {

            validateNoDuplicateIds();

            ClientConditionLoader.save(
                    CLIENT_CONDITIONS_PATH,
                    new ArrayList<>(conditions)
            );

            dirty = false;

            if (onSaved != null) {
                onSaved.run();
            }

            setStatus(
                    "Condições salvas em "
                            + CLIENT_CONDITIONS_PATH
                            + "."
            );

        } catch (IOException | IllegalArgumentException e) {

            showError(
                    "Não foi possível salvar as condições",
                    e.getMessage()
            );

            setStatus("Existem alterações não salvas.");
        }
    }

    @FXML
    private void onReload() {

        if (dirty) {

            Alert confirmation =
                    new Alert(Alert.AlertType.CONFIRMATION);

            confirmation.setTitle("Descartar alterações");

            confirmation.setHeaderText(
                    "Existem alterações não salvas."
            );

            confirmation.setContentText(
                    "Deseja descartar as alterações e recarregar o JSON?"
            );

            if (confirmation.showAndWait()
                    .orElse(javafx.scene.control.ButtonType.CANCEL)
                    != javafx.scene.control.ButtonType.OK) {

                return;
            }
        }

        tableClients.getSelectionModel().clearSelection();

        selectedCondition = null;

        loadInitialData();
    }

    @FXML
    private void onAddCategory() {

        ProductCategory category = comboCategory.getValue();

        if (category == null) {

            showWarning(
                    "Categoria não selecionada",
                    "Selecione uma categoria."
            );

            return;
        }

        try {

            Integer percent = parseOptionalPercent(
                    txtCategoryPercent.getText(),
                    "percentual da categoria"
            );

            if (percent == null) {

                throw new IllegalArgumentException(
                        "Informe o percentual da categoria."
                );
            }

            boolean alreadyExists = categoryRows.stream()
                    .anyMatch(row ->
                            row.getCategory().equals(category)
                    );

            if (alreadyExists) {

                throw new IllegalArgumentException(
                        "Essa categoria já foi adicionada ao cadastro."
                );
            }

            categoryRows.add(
                    new CategoryPercentRow(category, percent)
            );

            comboCategory.getSelectionModel().clearSelection();

            txtCategoryPercent.clear();

        } catch (IllegalArgumentException e) {

            showWarning(
                    "Verifique o percentual",
                    e.getMessage()
            );
        }
    }

    @FXML
    private void onRemoveCategory() {

        CategoryPercentRow selected =
                tableCategoryPercent.getSelectionModel()
                        .getSelectedItem();

        if (selected != null) {
            categoryRows.remove(selected);
        }
    }

    private void showCondition(ClientCondition condition) {

        selectedCondition = condition;

        txtCustomerId.setText(
                String.valueOf(condition.getCustomerId())
        );

        txtSocialReason.setText(
                nullSafe(condition.getSocialReason())
        );

        txtGeneralPercent.setText(
                condition.getShippingConditionAll() == null
                        ? ""
                        : String.valueOf(
                        condition.getShippingConditionAll()
                )
        );

        chkConditionAll.setSelected(
                Boolean.TRUE.equals(condition.getConditionAll())
        );

        categoryRows.clear();

        for (Map.Entry<ProductCategory, Integer> entry :
                condition.getShippingConditions().entrySet()) {

            if (entry.getKey() != null && entry.getValue() != null) {

                categoryRows.add(
                        new CategoryPercentRow(
                                entry.getKey(),
                                entry.getValue()
                        )
                );
            }
        }

        updateCategoryControls();
    }

    private void clearForm() {

        txtCustomerId.clear();

        txtSocialReason.clear();

        txtGeneralPercent.clear();

        chkConditionAll.setSelected(false);

        categoryRows.clear();

        comboCategory.getSelectionModel().clearSelection();

        txtCategoryPercent.clear();

        updateCategoryControls();
    }

    private void updateCategoryControls() {

        boolean generalForAll = chkConditionAll.isSelected();

        comboCategory.setDisable(generalForAll);

        txtCategoryPercent.setDisable(generalForAll);

        tableCategoryPercent.setDisable(generalForAll);

        btnRemoveCategory.setDisable(generalForAll);

        btnAddCategory.setDisable(generalForAll);
    }

    private long parseCustomerId() {

        String value = txtCustomerId.getText();

        if (value == null || value.isBlank()) {

            throw new IllegalArgumentException(
                    "Informe o código (customerId) do cliente."
            );
        }

        try {

            long id = Long.parseLong(value.trim());

            if (id < 0) {
                throw new NumberFormatException();
            }

            return id;

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "O código do cliente deve ser "
                            + "um número inteiro não negativo."
            );
        }
    }

    private Integer parseOptionalPercent(
            String value,
            String fieldName
    ) {

        if (value == null || value.isBlank()) {
            return null;
        }

        try {

            int percent = Integer.parseInt(value.trim());

            if (percent < 0 || percent > 100) {
                throw new NumberFormatException();
            }

            return percent;

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "O " + fieldName
                            + " deve ser um número inteiro entre 0 e 100."
            );
        }
    }

    private void ensureUniqueCustomerId(long customerId) {

        boolean duplicate = conditions.stream()
                .anyMatch(condition ->
                        condition.getCustomerId() == customerId
                                && condition != selectedCondition
                );

        if (duplicate) {

            throw new IllegalArgumentException(
                    "Já existe um cadastro para o customerId "
                            + customerId + "."
            );
        }
    }

    private void validateNoDuplicateIds() {

        Set<Long> ids = new HashSet<>();

        for (ClientCondition condition : conditions) {

            if (!ids.add(condition.getCustomerId())) {

                throw new IllegalArgumentException(
                        "Há mais de um cadastro com customerId "
                                + condition.getCustomerId() + "."
                );
            }
        }
    }

    private String formatPercent(Integer value) {

        return value == null
                ? "—"
                : value + "%";
    }

    private String nullSafe(String value) {

        return value == null ? "" : value;
    }

    private void setStatus(String message) {

        lblStatus.setText(message);
    }

    private void showWarning(String title, String message) {

        Alert alert = new Alert(Alert.AlertType.WARNING);

        alert.setTitle(title);

        alert.setHeaderText(null);

        alert.setContentText(message);

        alert.showAndWait();
    }

    private void showError(String title, String message) {

        Alert alert = new Alert(Alert.AlertType.ERROR);

        alert.setTitle(title);

        alert.setHeaderText(null);

        alert.setContentText(
                message == null
                        ? "Erro não especificado."
                        : message
        );

        alert.showAndWait();
    }

    public static class CategoryPercentRow {

        private final ProductCategory category;

        private final int percent;

        public CategoryPercentRow(
                ProductCategory category,
                int percent
        ) {

            this.category = category;

            this.percent = percent;
        }

        public ProductCategory getCategory() {
            return category;
        }

        public int getPercent() {
            return percent;
        }
    }
}