package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.services.CollectionMapFormatter;
import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.services.OrderStatusCalculator;
import com.allancleitonppma.sscagent.application.usecase.*;
import com.allancleitonppma.sscagent.desktop.alerts.DefaultAlert;
import com.allancleitonppma.sscagent.desktop.dto.OrderDTO;
import com.allancleitonppma.sscagent.desktop.util.DataChangeListener;
import com.allancleitonppma.sscagent.desktop.util.DataMode;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderStockBox;
import com.allancleitonppma.sscagent.infrastructure.adapters.json.JsonSalesLoadReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.pdf.PdfSalesLoadReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorSnapshotImporter;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqlitePalletReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqliteStockBoxReader;
import com.allancleitonppma.sscagent.infrastructure.config.*;
import javafx.collections.FXCollections;

import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import javafx.concurrent.Task;
import javafx.application.Platform;

import java.util.concurrent.atomic.AtomicBoolean;

public class OrderChargeFileController implements Initializable, DataChangeListener {
    @FXML
    private ProgressBar progressGeneration;
    @FXML
    public Button btnConsolidate;
    @FXML
    private TextField txtImportPath;
    @FXML
    private Button btnLoaderFile;

    @FXML
    private TextField txtNewCondition;
    @FXML
    private TextField txtNewCode;
    @FXML
    private TextField txtNewQuantity;
    @FXML
    private TextField txtNewOrder;

    @FXML private TextField txtNewSequence;
    @FXML private TextField txtNewCustomer;

    @FXML
    private Label lbStatusApply;

    private int actualLineSelected;

    @FXML
    private TableColumn<OrderDTO,String> tableColumnProduct;
    @FXML
    private TableColumn<OrderDTO,String> tableColumNeed;
    @FXML
    private TableColumn<OrderDTO,String> tableColumnCondition;
    @FXML
    private TableColumn<OrderDTO,String> tableColumnInstruction;
    @FXML
    private TableColumn<OrderDTO, String> colSequence;
    @FXML
    private TableColumn<OrderDTO, String> colStatus;
    @FXML
    private TableView<OrderDTO> tableViewOrderCharge = new TableView<>();

    private List<DataChangeListener> listers = new ArrayList<>();

    private List<OrderPreview> orders = new ArrayList<>();

    private List<ClientCondition> clientConditions = null;

    private Set<Long> customerIdsComRegra = new HashSet<>();

    private Consumer<List<PickingMap>> onMapsGenerated;


    private final AtomicLong statusGeneration = new java.util.concurrent.atomic.AtomicLong();

    private volatile List<StockBox> statusStockCache;

    private final AtomicBoolean generationInProgress = new AtomicBoolean(false);


    public void setOnMapsGenerated(Consumer<List<PickingMap>> onMapsGenerated) {
        this.onMapsGenerated = onMapsGenerated;
    }

    private void loadIdClients() throws IOException {
        clientConditions = ClientConditionLoader.loadDefault();
        customerIdsComRegra.clear();
        clientConditions.forEach(x -> customerIdsComRegra.add(x.getCustomerId()));
    }

    @FXML
    public void onGenerateMapAction() {

        // Impede duas gerações simultâneas.
        if (!generationInProgress.compareAndSet(false, true)) {
            return;
        }

        // Captura os pedidos enquanto ainda estamos na thread JavaFX.
        List<OrderPreview> ordersSnapshot = List.copyOf(orders);

        if (ordersSnapshot.isEmpty()) {
            generationInProgress.set(false);
            lbStatusApply.setText("Não existem pedidos para gerar o mapa.");
            return;
        }

        setGenerationUiBusy(true);
        lbStatusApply.setText("Gerando mapa... aguarde.");

        Task<List<PickingMap>> task = new Task<>() {

            @Override
            protected List<PickingMap> call() throws Exception {

                // Carrega as condições em variáveis locais.
                // Evita trabalhar com coleções compartilhadas com a interface.
                List<ClientCondition> conditions = ClientConditionLoader.loadDefault();

                MirrorDatabase mirror = new MirrorDatabase(Path.of("Data", "espelho.db"));

                var importPallet = new ImportPallet(DataMode.isDatabaseMode() ? new SqlitePalletReader(mirror) : new ExcelLoaderPallet(Path.of("Data", "Pallet.xls")));

                var importStockBox = new ImportStockBox(DataMode.isDatabaseMode() ? new SqliteStockBoxReader(mirror) : new ExcelLoaderStockBox(Path.of("Data", "StockBox.xls")));

                var converter = new OrderPreviewConverter(new InterpretationEngine());

                var interpretedOrders = converter.converter(ordersSnapshot);

                LastVisitedPalletStore lastVisitedPalletStore = new LastVisitedPalletStore();

                var generateCollectionMap = new GenerateCollectionMap(
                        importPallet,
                        importStockBox,
                        PickingConfigLoader.loadDefault(),
                        CollectionProfileLoader.loadDefault(),
                        lastVisitedPalletStore.load(),
                        conditions,
                        ProductCategoryLoader.loadDefault()
                );

                generateCollectionMap.setProgressListener((done, total) -> {
                    updateProgress(done, total);
                    updateMessage("Gerando mapa... " + done + " de " + total);
                });

                /*--------------------------------------------------------------------------------
                System.out.println("Modo banco: " + DataMode.isDatabaseMode());
                System.out.println("Caixas do primeiro produto: "
                        + importStockBox.StockBoxLoadAll(
                        interpretedOrders.get(0).getProduct()).size()
                        + " produto=" + interpretedOrders.get(0).getProduct());

                //---------------------------------------------------------------------------------*/

                // Geração propriamente dita.
                generateCollectionMap.toGenerate(interpretedOrders);

                Map<String, String> lastPallets = new HashMap<>();

                for (PickingMap map : generateCollectionMap.getGeneratedMaps()) {

                    if (map.getPalletToRemoveBoxes() == null) {
                        continue;
                    }

                    lastPallets.put(
                            map.getPalletToRemoveBoxes().getProductCode(),
                            map.getPalletToRemoveBoxes().getPalletID()
                    );
                }

                lastVisitedPalletStore.updateAndSave(generateCollectionMap.getGeneratedMaps());

                System.out.println(
                        new CollectionMapFormatter()
                                .format(generateCollectionMap.getGeneratedMaps())
                );

                return new ArrayList<>(generateCollectionMap.getGeneratedMaps());
            }
        };

        task.setOnSucceeded(event -> {
            progressGeneration.progressProperty().unbind();
            progressGeneration.setProgress(0);
            progressGeneration.setVisible(false);

            try {
                List<PickingMap> generatedMaps = task.getValue();

                // Atualiza os dados compartilhados na thread JavaFX.
                clientConditions = ClientConditionLoader.loadDefault();

                customerIdsComRegra.clear();

                clientConditions.forEach(condition ->
                        customerIdsComRegra.add(condition.getCustomerId())
                );

                if (onMapsGenerated != null) {
                    onMapsGenerated.accept(generatedMaps);
                }

                lbStatusApply.setText(
                        "Mapa gerado com sucesso! " + generatedMaps.size() + " mapas."
                );

            } catch (Exception e) {
                e.printStackTrace();
                lbStatusApply.setText("Erro ao apresentar os mapas: " + e.getMessage());

            } finally {
                generationInProgress.set(false);
                setGenerationUiBusy(false);
            }
        });

        task.setOnFailed(event -> {
            progressGeneration.progressProperty().unbind();
            progressGeneration.setProgress(0);
            progressGeneration.setVisible(false);

            Throwable error = task.getException();

            if (error != null) {
                error.printStackTrace();
            }

            lbStatusApply.setText(
                    "Erro ao gerar mapa: "
                            + (error != null ? error.getMessage() : "Erro desconhecido")
            );

            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Erro ao gerar mapa");
            alert.setHeaderText("Não foi possível gerar o mapa.");
            alert.setContentText(error == null ? "Erro desconhecido."
                    : error.getMessage());

            if (error != null) {
                java.io.StringWriter sw = new java.io.StringWriter();
                error.printStackTrace(new java.io.PrintWriter(sw));
                javafx.scene.control.TextArea area =
                        new javafx.scene.control.TextArea(sw.toString());
                area.setEditable(false);
                area.setWrapText(true);
                alert.getDialogPane().setExpandableContent(area);
            }

            alert.showAndWait();

            generationInProgress.set(false);
            setGenerationUiBusy(false);
        });

        task.setOnCancelled(event -> {
            progressGeneration.progressProperty().unbind();
            progressGeneration.setProgress(0);
            progressGeneration.setVisible(false);

            lbStatusApply.setText("Geração cancelada.");

            generationInProgress.set(false);
            setGenerationUiBusy(false);
        });

        Thread thread = new Thread(task, "sscagent-map-generation");
        thread.setDaemon(true);

        progressGeneration.progressProperty().bind(task.progressProperty());
        progressGeneration.setVisible(true);

        thread.start();
    }

    private void setGenerationUiBusy(boolean busy) {

        tableViewOrderCharge.setDisable(busy);

        btnConsolidate.setDisable(busy);
        btnLoaderFile.setDisable(busy);

        txtNewCondition.setDisable(busy);
        txtNewCode.setDisable(busy);
        txtNewQuantity.setDisable(busy);
        txtNewOrder.setDisable(busy);
    }

    @FXML
    public void onBtnConsolidateAction(){
        try {

            if(!orders.isEmpty()){
                tableViewOrderCharge.refresh();
            }

            loadIdClients();

            var consolidateOrders = new ArrayList<>(Objects.requireNonNull(ConsolidateSalesLoad.consolidate(Path.of(txtImportPath.getText()), null, orders, customerIdsComRegra)));

            ObservableList<OrderDTO> orderDTOS = FXCollections.observableArrayList(consolidateOrders.stream().map(orderPreview1 -> new OrderDTO(
                    orderPreview1.getId(),
                    sequencesOf(orderPreview1),
                    orderPreview1.getEtiquetteCode(),
                    String.valueOf(orderPreview1.getNeed()),
                    orderPreview1.getCondition(),
                    orderPreview1.getOrder(),
                    orderPreview1.getInstruction()
            )).toList());

            orders.clear();
            orders.addAll(consolidateOrders);
            consolidateOrders.clear();
            tableViewOrderCharge.setItems(orderDTOS);


            notifyDataChangerListeners();
        }catch (NumberFormatException e) {

            DefaultAlert.showAlert("Erro!", "Parce Error", e.getMessage(), Alert.AlertType.ERROR);

        } catch (IOException e) {
            e.printStackTrace();
            throw new RuntimeException(e);
        }

        refreshOrderStatus(false);
    }


    @FXML
    public void onNewOrderAction(){
        if((!txtNewCode.getText().isEmpty()) && (!txtNewQuantity.getText().isEmpty()) && (!txtNewOrder.getText().isEmpty())) {
            //subscribeDataChangeListener(this);

            OrderPreview origin = null;
            if(actualLineSelected >= 0 && actualLineSelected < orders.size()){
                origin = orders.get(actualLineSelected);
            }

            boolean manualOrder = !txtNewSequence.getText().isBlank() || !txtNewCustomer.getText().isBlank();

            if (!manualOrder) {
                for (OrderPreview orderPreview : orders) {
                    if (Objects.equals(orderPreview.getEtiquetteCode(), txtNewCode.getText()))
                        subtractValue(txtNewQuantity.getText(), actualLineSelected);
                }
            }

            String[] codes = manualOrder ? resolveProductCodes(txtNewCode.getText()) : null;
            if (manualOrder && codes == null) {
                lbStatusApply.setText("Produto não encontrado!");
                return;
            }
            String product = !manualOrder && origin != null ? origin.getProduct() : codes[0];
            String etiquetteCode = codes == null ? null : codes[1];
            OrderPreview newOrder = new OrderPreview(UUID.randomUUID(), product, Double.parseDouble(txtNewQuantity.getText()), txtNewCondition.getText(), txtNewOrder.getText(), "");

            if (manualOrder) {
                Integer sequence = txtNewSequence.getText().isBlank() ? null  : Integer.valueOf(txtNewSequence.getText().trim());
                Long customerId = txtNewCustomer.getText().isBlank() ? null  : Long.valueOf(txtNewCustomer.getText().trim());
                newOrder.setSequence(sequence);
                newOrder.setCustomerId(customerId);
                newOrder.setEtiquetteCode(etiquetteCode);
                newOrder.setIdentities(List.of(new OrderIdentity(sequence, customerId)));
            } else if (origin != null) {
                newOrder.setCustomerId(origin.getCustomerId());
                newOrder.setEtiquetteCode(origin.getEtiquetteCode());
                newOrder.setSequence(origin.getSequence());
                newOrder.setIdentities(origin.getIdentities());
            }

            orders.add(newOrder);
            lbStatusApply.setText("Sucesso!");

            txtNewCode.setText("");
            txtNewCondition.setText("");
            txtNewQuantity.setText("");
            txtNewOrder.setText("");
            txtNewSequence.setText("");
            txtNewCustomer.setText("");

            notifyDataChangerListeners();
        }else{
            lbStatusApply.setText("Falhou!");
        }
    }

    private String[] resolveProductCodes(String typedCode) {
        List<StockBox> boxes = statusStockCache;
        if (boxes == null || typedCode == null) {
            return null;
        }
        String code = typedCode.trim();
        for (StockBox box : boxes) {
            if (box == null) {
                continue;
            }
            String sankhya = box.getSankhyaId() == null
                    ? null : String.valueOf(box.getSankhyaId());
            String etiquette = box.getIntegrationCode() == null
                    ? null : String.valueOf(box.getIntegrationCode());
            if (code.equals(sankhya) || code.equals(etiquette)) {
                return new String[]{sankhya, etiquette};
            }
        }
        return null;
    }

    @FXML
    public void onLoaderAction(){

        try {

            var salesLoadUseCase = OnOpenFileAction();
            if (salesLoadUseCase == null) {
                return;
            }

            if(!orders.isEmpty()){
                orders.clear();
                tableViewOrderCharge.refresh();
            }

            loadIdClients();

            orders.addAll(Objects.requireNonNull(ConsolidateSalesLoad.consolidate(Path.of(txtImportPath.getText()), salesLoadUseCase, null, customerIdsComRegra)));


            ObservableList<OrderDTO> orderDTOS = FXCollections.observableArrayList(orders.stream().map(orderPreview1 -> new OrderDTO(
                    orderPreview1.getId(),
                    sequencesOf(orderPreview1),
                    orderPreview1.getEtiquetteCode(),
                    String.valueOf(orderPreview1.getNeed()),
                    orderPreview1.getCondition(),
                    orderPreview1.getOrder(),
                    orderPreview1.getInstruction()
            )).toList());

            tableViewOrderCharge.setItems(orderDTOS);


            btnConsolidate.setDisable(false);

            notifyDataChangerListeners();
        }catch (NumberFormatException e) {

            DefaultAlert.showAlert("Erro!", "Parce Error", e.getMessage(), Alert.AlertType.ERROR);

        } catch (IOException e) {
            e.printStackTrace();
            throw new RuntimeException(e);
        }

        refreshOrderStatus(true);
    }

    private void notifyDataChangerListeners() {
        for(DataChangeListener listener : listers){
            listener.onDataChange();
        }
    }


    public ImportSalesLoadUseCase OnOpenFileAction(){
        FileChooser fileChooser = new FileChooser();

        fileChooser.setTitle("Selecionar arquivo");

        fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(
                        "Arquivos de carga",
                        "*.json",
                        "*.xls",
                        "*.xlsx",
                        "*.pdf"
                )
        );

        File file = fileChooser.showOpenDialog(txtImportPath.getScene().getWindow());

        if (file == null) {
            return null;
        }

        String fileName = file.toString();


        txtImportPath.setText(file.getAbsolutePath());
        int lastDot = fileName.lastIndexOf('.');

        if (lastDot == -1) {
            return null;
        }

        if(fileName.substring(lastDot).equals(".pdf")){
            return new ImportSalesLoadUseCase(new PdfSalesLoadReader());
        }

        if(fileName.substring(lastDot).equals(".json")){
            return new ImportSalesLoadUseCase(new JsonSalesLoadReader());
        }

        return null;
    }

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        initializeNodes();
        tableViewOrderCharge.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        btnConsolidate.setDisable(true);
        refreshOrderStatus(true);

        //--------TEMPORARIO PARA CARREGAR O ESTOQUE NO ESPELHO DO DB
        /*Thread importThread = new Thread(() -> {
            try {
                importSnapshotToMirror();
                System.out.println("Snapshot importado para o espelho.");
            } catch (IOException e) {
                e.printStackTrace();
            }
        }, "sscagent-import-mirror");
        importThread.setDaemon(true);
        importThread.start();*/
    }



    public void initializeNodes(){
        tableColumnProduct.setCellValueFactory(new PropertyValueFactory<>("product"));
        tableColumNeed.setCellValueFactory(new PropertyValueFactory<>("need"));
        tableColumnCondition.setCellValueFactory(new PropertyValueFactory<>("condition"));
        tableColumnInstruction.setCellValueFactory(new PropertyValueFactory<>("instruction"));
        colSequence.setCellValueFactory(new PropertyValueFactory<>("sequence"));
        colStatus.setCellValueFactory(new PropertyValueFactory<>("status"));

        tableViewOrderCharge.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                deleteItemTableView();
            }

            listenerSelectTableView();
        });

        colStatus.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                String color = "#E8EDF2";
                if (!empty && item != null && item.contains("saldo:")) {
                    try {
                        int saldo = Integer.parseInt(
                                item.substring(item.indexOf("saldo:") + 6).trim());
                        color = saldo < 0 ? "#FF6B6B" : "#7BD88A";
                    } catch (NumberFormatException ignored) {
                    }
                }
                setStyle("-fx-font-family: 'Consolas'; -fx-text-fill: " + color + ";");
            }
        });

        tableColumNeed.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    return;
                }
                try {
                    double need = Double.parseDouble(item.trim().replace(",", "."));
                    setText(String.format(Locale.forLanguageTag("pt-BR"), "%,.3f", need));
                } catch (NumberFormatException e) {
                    setText(item);
                }

            }
        });

        initializeConditionEditor();
        initializeInstructionEditor();
        subscribeDataChangeListener(this);
    }

    public void subscribeDataChangeListener(DataChangeListener lister){
        listers.add(lister);
    }

    private String sequencesOf(OrderPreview orderPreview) {
        if (orderPreview.getIdentities() == null
                || orderPreview.getIdentities().isEmpty()) {
            return orderPreview.getSequence() == null
                    ? "" : String.valueOf(orderPreview.getSequence());
        }
        return orderPreview.getIdentities().stream()
                .map(identity -> identity.sequence())
                .filter(sequence -> sequence != null)
                .distinct()
                .map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private void upDateTableVew(){
        ObservableList<OrderDTO> orderDTOS = FXCollections.observableArrayList(orders.stream().map(orderPreview1 -> new OrderDTO(
                orderPreview1.getId(),
                sequencesOf(orderPreview1),
                orderPreview1.getEtiquetteCode(),
                String.valueOf(orderPreview1.getNeed()),
                orderPreview1.getCondition(),
                orderPreview1.getOrder(),
                orderPreview1.getInstruction()
        )).toList());

        tableViewOrderCharge.setItems(orderDTOS);
        refreshOrderStatus(false);
    }

    @Override
    public void onDataChange() {
        upDateTableVew();
    }

    private void listenerSelectTableView(){
        OrderDTO orderSelect = tableViewOrderCharge.getSelectionModel().getSelectedItem();

        if (orderSelect != null) {
                    //System.out.println("Indice"+tableViewOrderCharge.getSelectionModel().getSelectedIndex());
            txtNewCode.setText(orderSelect.getProduct());
            txtNewOrder.setText(orderSelect.getOrder());
            actualLineSelected = tableViewOrderCharge.getSelectionModel().getSelectedIndex();
        }
    }

    private void subtractValue(String value, Integer index){
        orders.forEach( orderPreview -> {

            if (Objects.equals(orderPreview.getId(),
                    tableViewOrderCharge.getItems().get(index).getId())){
                orderPreview.updateNeed(value);
            }
        });

        upDateTableVew();

    }

    private void deleteItemTableView(){
        OrderDTO orderSelect = tableViewOrderCharge.getSelectionModel().getSelectedItem();

        if (orderSelect != null) {

            orders.removeIf(x ->
                    Objects.equals(x.getId(), orderSelect.getId())
            );

            upDateTableVew();

            //subscribeDataChangeListener(this);
        }


    }

    private void editCondition(OrderDTO order) {

        TextInputDialog dialog =
                new TextInputDialog(order.getCondition());

        dialog.setTitle("Editar condição");

        dialog.setHeaderText(
                "Alterar condição do produto "
                        + order.getProduct()
        );

        dialog.setContentText("Condição:");

        Optional<String> result =
                dialog.showAndWait();

        result.ifPresent(newCondition -> {

            orders.stream()
                    .filter(orderPreview ->
                            Objects.equals(
                                    orderPreview.getId(),
                                    order.getId()
                            )
                    )
                    .findFirst()
                    .ifPresent(orderPreview -> {

                        // Altera a condição
                        orderPreview.setCondition(newCondition);

                        // Remove a instrução
                        orderPreview.setInstruction("null");
                    });

            // Atualiza a TableView
            upDateTableVew();
        });
    }


    private void initializeConditionEditor() {

        tableColumnCondition.setCellFactory(column -> {

            TableCell<OrderDTO, String> cell =
                    new TableCell<>() {

                        @Override
                        protected void updateItem(
                                String item,
                                boolean empty
                        ) {
                            super.updateItem(item, empty);

                            if (empty) {
                                setText(null);
                            } else {
                                setText(item);
                            }
                        }
                    };

            cell.setOnContextMenuRequested(event -> {

                if (cell.isEmpty()) {
                    return;
                }

                OrderDTO orderSelect =
                        tableViewOrderCharge
                                .getItems()
                                .get(cell.getIndex());

                editCondition(orderSelect);
            });

            return cell;
        });
    }


    private void initializeInstructionEditor() {

        tableColumnInstruction.setCellFactory(column -> {

            TableCell<OrderDTO, String> cell =
                    new TableCell<>() {

                        @Override
                        protected void updateItem(
                                String item,
                                boolean empty
                        ) {
                            super.updateItem(item, empty);

                            if (empty) {
                                setText(null);
                            } else {
                                setText(item);
                            }
                        }
                    };

            cell.setOnContextMenuRequested(event -> {

                if (cell.isEmpty()) {
                    return;
                }

                OrderDTO orderSelect =
                        tableViewOrderCharge
                                .getItems()
                                .get(cell.getIndex());

                orders.stream()
                        .filter(orderPreview ->
                                Objects.equals(
                                        orderPreview.getId(),
                                        orderSelect.getId()
                                )
                        )
                        .findFirst()
                        .ifPresent(orderPreview ->
                                orderPreview.setInstruction("null")
                        );

                upDateTableVew();
            });

            return cell;
        });
    }

    private void refreshOrderStatus(boolean reloadStock) {
        long generation = statusGeneration.incrementAndGet();

        List<OrderStatusCalculator.Row> rows = orders.stream()
                .map(preview -> new OrderStatusCalculator.Row(
                        preview.getId(),
                        preview.getProduct(),
                        preview.getNeed(),
                        preview.getCondition()))
                .toList();

        for (OrderDTO dto : tableViewOrderCharge.getItems()) {
            dto.setStatus("calculando...");
        }
        tableViewOrderCharge.refresh();

        Task<Map<UUID, String>> task = new Task<>() {
            @Override
            protected Map<UUID, String> call() throws Exception {
                List<StockBox> boxes = statusStockCache;
                if (reloadStock || boxes == null) {
                    boxes = DataMode.isDatabaseMode() ? new SqliteStockBoxReader(new MirrorDatabase(Path.of("Data", "espelho.db"))).loadAllBoxes() : new ExcelLoaderStockBox(Path.of("Data", "StockBox.xls")).loadAllBoxes();
                    statusStockCache = boxes;
                }
                return new OrderStatusCalculator(new InterpretationEngine())
                        .calculate(rows, boxes,
                                PickingConfigLoader.loadDefault());
            }
        };

        task.setOnSucceeded(event -> {
            if (generation != statusGeneration.get()) {
                return;
            }
            Map<UUID, String> statusById = task.getValue();
            for (OrderDTO dto : tableViewOrderCharge.getItems()) {
                dto.setStatus(statusById.getOrDefault(
                        dto.getId(), "status indisponível"));
            }
            tableViewOrderCharge.refresh();
        });

        task.setOnFailed(event -> {
            if (generation != statusGeneration.get()) {
                return;
            }
            Throwable error = task.getException();
            for (OrderDTO dto : tableViewOrderCharge.getItems()) {
                dto.setStatus("status indisponível");
            }
            tableViewOrderCharge.refresh();
            lbStatusApply.setText("Erro ao calcular status: "
                    + (error == null ? "erro desconhecido"
                    : error.getMessage()));
        });

        Thread thread = new Thread(task, "sscagent-order-status");
        thread.setDaemon(true);
        thread.start();
    }


    @FXML
    public void onClearTableAction() {
        orders.clear();
        actualLineSelected = -1;
        txtImportPath.setText("");
        upDateTableVew();
        lbStatusApply.setText("Tabela limpa!");
    }


    private void importSnapshotToMirror() throws IOException {
        var palletReader = new ExcelLoaderPallet(Path.of("Data", "Pallet.xls"));
        var boxReader = new ExcelLoaderStockBox(Path.of("Data", "StockBox.xls"));
        MirrorDatabase mirror = new MirrorDatabase(Path.of("Data", "espelho.db"));
        new MirrorSnapshotImporter(mirror).importSnapshot(
                palletReader.palletLoadAll(),
                boxReader.loadAllBoxes(),
                "Planilhas Data");
    }
}
