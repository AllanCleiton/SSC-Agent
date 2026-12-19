package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.services.CollectionMapFormatter;
import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.usecase.*;
import com.allancleitonppma.sscagent.desktop.alerts.DefaultAlert;
import com.allancleitonppma.sscagent.desktop.dto.OrderDTO;
import com.allancleitonppma.sscagent.desktop.util.DataChangeListener;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderStockBox;
import com.allancleitonppma.sscagent.infrastructure.adapters.json.JsonSalesLoadReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.pdf.PdfSalesLoadReader;
import com.allancleitonppma.sscagent.infrastructure.config.ClientConditionLoader;
import com.allancleitonppma.sscagent.infrastructure.config.CollectionProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.config.PickingConfigLoader;
import com.allancleitonppma.sscagent.infrastructure.config.ProductCategoryLoader;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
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

public class OrderChargeFileController implements Initializable, DataChangeListener {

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
    private TableView<OrderDTO> tableViewOrderCharge = new TableView<>();

    private List<DataChangeListener> listers = new ArrayList<>();

    private List<OrderPreview> orders = new ArrayList<>();

    private List<ClientCondition> clientConditions = null;

    private Set<Long> customerIdsComRegra = new HashSet<>();

    private void loadIdClients() throws IOException {

        if(clientConditions == null) {
            clientConditions = ClientConditionLoader.loadDefault();

            clientConditions.forEach(
                    x -> {
                        customerIdsComRegra.add(x.getCustomerId());
                    }
            );
        }
    }

    @FXML
    public void onGenerateMapAction(){
        try {
            loadIdClients();

            var importPallet = new ImportPallet(
                    new ExcelLoaderPallet(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\Pallet.xls")));
            var importStockBox = new ImportStockBox(
                    new ExcelLoaderStockBox(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\StockBox.xls")));

            var converter = new OrderPreviewConverter(new InterpretationEngine());
            var interpretedOrders = converter.converter(orders);

            var generateCollectionMap = new GenerateCollectionMap(
                    importPallet,
                    importStockBox,
                    PickingConfigLoader.loadDefault(),
                    CollectionProfileLoader.loadDefault(),
                    Map.of(),
                    clientConditions,
                    ProductCategoryLoader.loadDefault()
            );

            var caixas11046 = importStockBox.StockBoxLoadAll("11046");
            var caixas200149 = importStockBox.StockBoxLoadAll("200149");
            System.out.println("Caixas 11046: " + caixas11046.size());
            System.out.println("Caixas 200149: " + caixas200149.size());
            if (!caixas11046.isEmpty()) {
                var caixa = caixas11046.get(0);
                System.out.println("Peso: " + caixa.getNetWeight()
                        + " | Fab: " + caixa.getProductionDate()
                        + " | Val: " + caixa.getExpirationDate());
            }
            System.out.println("Paletes 11046: " + importPallet.palletLoadAll("11046").size());
            System.out.println("Paletes 1044: " + importPallet.palletLoadAll("1044").size());
            System.out.println("Pedidos com expressão: " + interpretedOrders.stream()
                    .filter(o -> o.getExpression() != null).count());

            generateCollectionMap.toGenerate(interpretedOrders);

            generateCollectionMap.toGenerate(interpretedOrders);

            System.out.println(new CollectionMapFormatter()
                    .format(generateCollectionMap.getGeneratedMaps()));

            /*for (PickingMap pickingMap : generateCollectionMap.getGeneratedMaps()) {
                if (pickingMap.getOrders().isEmpty()) {
                    System.out.println("Mapa sem pedido | Planejadas: "
                            + pickingMap.getPlannedBoxes());
                    continue;
                }

                var order = pickingMap.getOrders().get(0);
                System.out.println("Produto Sankhya: " + order.getProduct()
                        + " | Apontamento: " + order.getEtiquetteCode()
                        + " | Pedidas: " + pickingMap.getRequestedBoxes()
                        + " | Planejadas: " + pickingMap.getPlannedBoxes()
                        + " | Deficit: " + pickingMap.getDeficit()
                        + " | Atendeu: " + pickingMap.orderSatisfied());

                for (Pallet pallet : pickingMap.getPallets()) {
                    System.out.println("  Palete " + pallet.getPalletID()
                            + " | Endereço: " + pallet.getAddress()
                            + " | Caixas: " + pallet.getExpectedBoxCount()
                            + " | Dias a vencer: " + pallet.getDaysToExpire());
                }

                if (pickingMap.getPalletToRemoveBoxes() != null) {
                    System.out.println("  Parcial: tirar "
                            + pickingMap.getQuantityToRemove()
                            + " caixas do palete "
                            + pickingMap.getPalletToRemoveBoxes().getPalletID());
                }
            }*/
        } catch (IOException e) {
            e.printStackTrace();
            lbStatusApply.setText("Erro ao gerar mapa: " + e.getMessage());
        }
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
    }


    @FXML
    public void onNewOrderAction(){
        if((!txtNewCode.getText().isEmpty()) && (!txtNewQuantity.getText().isEmpty()) && (!txtNewOrder.getText().isEmpty())) {
            subscribeDataChangeListener(this);

            OrderPreview origin = null;
            if(actualLineSelected >= 0 && actualLineSelected < orders.size()){
                origin = orders.get(actualLineSelected);
            }

            for(OrderPreview orderPreview : orders){
                if(Objects.equals(orderPreview.getEtiquetteCode(), txtNewCode.getText()))
                    subtractValue(txtNewQuantity.getText(),actualLineSelected);
            }

            String product = origin != null ? origin.getProduct() : txtNewCode.getText();

            OrderPreview newOrder = new OrderPreview(UUID.randomUUID(), product, Double.parseDouble(txtNewQuantity.getText()), txtNewCondition.getText(), txtNewOrder.getText(), "");

            if(origin != null){
                newOrder.setCustomerId(origin.getCustomerId());
                newOrder.setEtiquetteCode(origin.getEtiquetteCode());
            }

            orders.add(newOrder);
            lbStatusApply.setText("Sucesso!");

            txtNewCode.setText("");
            txtNewCondition.setText("");
            txtNewQuantity.setText("");
            txtNewOrder.setText("");

            notifyDataChangerListeners();
        }else{
            lbStatusApply.setText("Falhou!");
        }
    }

    @FXML
    public void onLoaderAction(){

        try {

            var salesLoadUseCase  = OnOpenFileAction();

            if(!orders.isEmpty()){
                orders.clear();
                tableViewOrderCharge.refresh();
            }

            loadIdClients();

            orders.addAll(Objects.requireNonNull(ConsolidateSalesLoad.consolidate(Path.of(txtImportPath.getText()), salesLoadUseCase, null, customerIdsComRegra)));


            ObservableList<OrderDTO> orderDTOS = FXCollections.observableArrayList(orders.stream().map(orderPreview1 -> new OrderDTO(
                    orderPreview1.getId(),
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

        /*if(fileName.substring(lastDot).equals(".xlsx") || fileName.substring(lastDot).equals(".xls")){
            return new ImportSalesLoadUseCase(new ExcelSalesLoadReader());
        }*/

        return null;
    }

    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {

        initializeNodes();

        btnConsolidate.setDisable(true);

    }



    public void initializeNodes(){
        tableColumnProduct.setCellValueFactory(new PropertyValueFactory<>("product"));
        tableColumNeed.setCellValueFactory(new PropertyValueFactory<>("need"));
        tableColumnCondition.setCellValueFactory(new PropertyValueFactory<>("condition"));
        tableColumnInstruction.setCellValueFactory(new PropertyValueFactory<>("instruction"));


        tableViewOrderCharge.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                deleteItemTableView();
            }

            listenerSelectTableView();
        });


        initializeConditionEditor();
        initializeInstructionEditor();
    }

    public void subscribeDataChangeListener(DataChangeListener lister){
        listers.add(lister);
    }

    private void upDateTableVew(){
        ObservableList<OrderDTO> orderDTOS = FXCollections.observableArrayList(orders.stream().map(orderPreview1 -> new OrderDTO(
                orderPreview1.getId(),
                orderPreview1.getEtiquetteCode(),
                String.valueOf(orderPreview1.getNeed()),
                orderPreview1.getCondition(),
                orderPreview1.getOrder(),
                orderPreview1.getInstruction()
        )).toList());

        tableViewOrderCharge.setItems(orderDTOS);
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

            if (orderPreview.getId() == tableViewOrderCharge.getItems().get(index).getId()){
                orderPreview.updateNeed(value);
            }
        });
        ObservableList<OrderDTO> orderDTOS =
                FXCollections.observableArrayList(
                        orders.stream()
                                .map(orderPreview1 -> new OrderDTO(
                                        orderPreview1.getId(),
                                        orderPreview1.getEtiquetteCode(),
                                        String.valueOf(orderPreview1.getNeed()),
                                        orderPreview1.getCondition(),
                                        orderPreview1.getOrder(),
                                        orderPreview1.getInstruction()
                                ))
                                .toList()
                );

        tableViewOrderCharge.setItems(orderDTOS);


    }

    private void deleteItemTableView(){
        OrderDTO orderSelect = tableViewOrderCharge.getSelectionModel().getSelectedItem();

        if (orderSelect != null) {

            orders.removeIf(x ->
                    Objects.equals(x.getId(), orderSelect.getId())
            );

            ObservableList<OrderDTO> orderDTOS =
                    FXCollections.observableArrayList(
                            orders.stream()
                                    .map(orderPreview1 -> new OrderDTO(
                                            orderPreview1.getId(),
                                            orderPreview1.getEtiquetteCode(),
                                            String.valueOf(orderPreview1.getNeed()),
                                            orderPreview1.getCondition(),
                                            orderPreview1.getOrder(),
                                            orderPreview1.getInstruction()
                                    ))
                                    .toList()
                    );

            tableViewOrderCharge.setItems(orderDTOS);
            subscribeDataChangeListener(this);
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


}
