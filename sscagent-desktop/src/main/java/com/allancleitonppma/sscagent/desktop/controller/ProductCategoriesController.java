package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.infrastructure.config.ClientConditionLoader;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.infrastructure.config.ProductCategoryLoader;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ProductCategoriesController {

    @FXML private TableView<ProductCategory> tableCategories;
    @FXML private TableColumn<ProductCategory, String> colCategoryName;
    @FXML private TableColumn<ProductCategory, String> colShelfLife;
    @FXML private TableColumn<ProductCategory, Integer> colProductCount;

    @FXML private TextField txtCategoryName;
    @FXML private TextField txtShelfLife;

    @FXML private TableView<String> tableProducts;
    @FXML private TableColumn<String, String> colProductCode;
    @FXML private TextField txtProductCode;

    @FXML private Label lblStatus;
    @FXML private Button btnRemoveProduct;

    private final ObservableList<ProductCategory> categories =
            FXCollections.observableArrayList();

    private final ObservableList<String> productCodes =
            FXCollections.observableArrayList();

    private ProductCategory selectedCategory;

    private boolean dirty;
    private boolean creatingNew;

    @FXML
    private void initialize() {

        configureTables();

        tableCategories.setItems(categories);
        tableProducts.setItems(productCodes);

        tableCategories.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {
                    if (newValue != null) {
                        showCategory(newValue);
                    }
                });

        loadInitialData();
    }

    private void configureTables() {

        colCategoryName.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(
                        cell.getValue().getCategoryName()
                ));

        colShelfLife.setCellValueFactory(cell -> {
            Integer shelfLife = cell.getValue().getShelfLife();

            return new ReadOnlyStringWrapper(
                    shelfLife == null ? "Não informada" : shelfLife + " dias"
            );
        });

        colProductCount.setCellValueFactory(cell ->
                new ReadOnlyObjectWrapper<>(
                        cell.getValue().getProductsContents().size()
                ));

        colProductCode.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(cell.getValue()));
    }

    private void loadInitialData() {

        try {
            categories.setAll(ProductCategoryLoader.loadDefault());

            dirty = false;
            clearForm();

            setStatus("Categorias carregadas do arquivo JSON.");

        } catch (IOException | RuntimeException e) {
            showError("Erro ao carregar categorias", e.getMessage());
            setStatus("Falha ao carregar categorias.");
        }
    }

    private void showCategory(ProductCategory category) {

        selectedCategory = category;
        creatingNew = false;

        txtCategoryName.setText(category.getCategoryName());
        txtShelfLife.setText(
                category.getShelfLife() == null
                        ? ""
                        : category.getShelfLife().toString()
        );

        // O nome fica bloqueado para preservar referências
        // existentes em ClientCondition.shippingConditions.
        txtCategoryName.setDisable(true);

        productCodes.setAll(category.getProductsContents());

        setStatus("Categoria selecionada: " + category.getCategoryName());
    }

    private void clearForm() {

        selectedCategory = null;
        creatingNew = false;

        txtCategoryName.clear();
        txtShelfLife.clear();
        txtProductCode.clear();

        txtCategoryName.setDisable(false);

        productCodes.clear();

        tableCategories.getSelectionModel().clearSelection();
        tableProducts.getSelectionModel().clearSelection();
    }

    @FXML
    private void onNew() {

        clearForm();

        creatingNew = true;
        txtCategoryName.setDisable(false);

        txtCategoryName.requestFocus();

        setStatus("Nova categoria. Preencha os dados e aplique as alterações.");
    }

    @FXML
    private void onApply() {

        try {
            String name = txtCategoryName.getText() == null
                    ? ""
                    : txtCategoryName.getText().trim();

            if (name.isBlank()) {
                showWarning("Informe o nome da categoria.");
                txtCategoryName.requestFocus();
                return;
            }

            Integer shelfLife = parseShelfLife();

            ProductCategory updated =
                    new ProductCategory(name, shelfLife);

            updated.getProductsContents().addAll(productCodes);

            if (creatingNew) {

                boolean duplicate = categories.stream()
                        .anyMatch(category ->
                                category.getCategoryName()
                                        .equalsIgnoreCase(name));

                if (duplicate) {
                    showWarning("Já existe uma categoria com esse nome.");
                    return;
                }

                categories.add(updated);

                tableCategories.getSelectionModel()
                        .select(updated);

            } else if (selectedCategory != null) {

                int index = categories.indexOf(selectedCategory);

                if (index < 0) {
                    showWarning("A categoria selecionada não foi encontrada.");
                    return;
                }

                // O nome permanece igual ao da categoria original.
                updated.setCategoryName(
                        selectedCategory.getCategoryName()
                );

                categories.set(index, updated);

                tableCategories.getSelectionModel()
                        .select(updated);
            } else {
                showWarning("Selecione uma categoria ou crie uma nova.");
                return;
            }

            dirty = true;
            selectedCategory = updated;
            creatingNew = false;

            txtCategoryName.setDisable(true);

            tableCategories.refresh();

            setStatus("Alterações aplicadas em memória. Ainda não foram salvas no JSON.");

        } catch (NumberFormatException e) {
            showWarning("A vida útil deve ser um número inteiro positivo.");
        } catch (IllegalArgumentException e) {
            showWarning(e.getMessage());
        }
    }

    private Integer parseShelfLife() {

        String value = txtShelfLife.getText();

        if (value == null || value.isBlank()) {
            return null;
        }

        int days = Integer.parseInt(value.trim());

        if (days <= 0) {
            throw new NumberFormatException();
        }

        return days;
    }

    @FXML
    private void onAddProduct() {

        String code = txtProductCode.getText();

        if (code == null || code.isBlank()) {
            showWarning("Informe o código do produto.");
            txtProductCode.requestFocus();
            return;
        }

        final String normalizedCode = code.trim();

        boolean alreadyExists = productCodes.stream()
                .anyMatch(existing ->
                        existing.equalsIgnoreCase(normalizedCode));

        if (alreadyExists) {
            showWarning("Esse código já está na lista.");
            return;
        }

        productCodes.add(normalizedCode);

        txtProductCode.clear();
        txtProductCode.requestFocus();

        if (selectedCategory != null || creatingNew) {
            setStatus("Código adicionado à lista em edição.");
        }
    }

    @FXML
    private void onRemoveProduct() {

        String selected = tableProducts.getSelectionModel()
                .getSelectedItem();

        if (selected == null) {
            showWarning("Selecione um código de produto para remover.");
            return;
        }

        productCodes.remove(selected);

        setStatus("Código removido da lista em edição.");
    }


    @FXML
    private void onDelete() {

        ProductCategory selected = tableCategories.getSelectionModel()
                .getSelectedItem();

        // Primeiro verifica se existe uma categoria selecionada.
        if (selected == null) {
            showWarning("Selecione uma categoria para excluir.");
            return;
        }

        // Verifica se a categoria está sendo utilizada por algum cliente.
        try {
            boolean categoryInUse = ClientConditionLoader.loadDefault()
                    .stream()
                    .anyMatch(condition ->
                            condition.getShippingConditions().keySet().stream()
                                    .anyMatch(category ->
                                            category.getCategoryName().equalsIgnoreCase(
                                                    selected.getCategoryName()
                                            )
                                    )
                    );

            if (categoryInUse) {
                showWarning(
                        "Esta categoria está sendo utilizada nas condições de clientes. "
                                + "Remova primeiro as referências antes de excluí-la."
                );
                return;
            }

        } catch (IOException e) {
            showError(
                    "Não foi possível verificar as referências",
                    e.getMessage()
            );
            return;
        }

        // Confirma a exclusão.
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Excluir categoria");
        alert.setHeaderText("Excluir " + selected.getCategoryName() + "?");
        alert.setContentText(
                "A categoria será removida da lista em memória. "
                        + "A exclusão definitiva ocorrerá ao salvar o JSON."
        );

        Optional<javafx.scene.control.ButtonType> result = alert.showAndWait();

        if (result.isPresent()
                && result.get() == javafx.scene.control.ButtonType.OK) {

            categories.remove(selected);

            dirty = true;
            clearForm();

            setStatus("Categoria excluída em memória. Salve para confirmar no JSON.");
        }
    }


    @FXML
    private void onSave() {

        try {
            ProductCategoryLoader.save(
                    Path.of("Data", "product-categories.json"),
                    new ArrayList<>(categories)
            );

            dirty = false;

            setStatus("Categorias salvas com sucesso no JSON.");

        } catch (IOException | RuntimeException e) {
            showError("Erro ao salvar categorias", e.getMessage());
            setStatus("Falha ao salvar. As alterações continuam em memória.");
        }
    }

    @FXML
    private void onReload() {

        if (dirty) {

            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle("Descartar alterações");
            alert.setHeaderText("Existem alterações ainda não salvas.");
            alert.setContentText(
                    "Deseja descartar as alterações e recarregar o JSON?"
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
        alert.setTitle("Atenção");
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
