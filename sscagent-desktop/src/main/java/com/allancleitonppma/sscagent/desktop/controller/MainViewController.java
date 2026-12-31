package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.desktop.alerts.ErrorAlert;
import com.allancleitonppma.sscagent.desktop.enums.ResizeDirection;
import com.allancleitonppma.sscagent.desktop.util.DataMode;
import com.allancleitonppma.sscagent.desktop.util.ExternalStockFactory;

import com.allancleitonppma.sscagent.desktop.util.RefreshDbFlow;
import com.allancleitonppma.sscagent.infrastructure.config.LastVisitedPalletStore;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Cursor;

import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import java.util.List;
import java.io.IOException;


import java.net.URL;
import java.util.ResourceBundle;


public class MainViewController implements Initializable {

    /** INICIO BLOCO DO NOVO COMPORTAMENTO DA TELA PRINCIPAL*/
    @FXML
    private ComboBox<String> comboBoxDataMode;

    @FXML
    private TabPane tabPaneMain;

    @FXML
    private Button btnRefreshDb;

    private Tab tabOrderCharge;

    private Tab tabCollectMap;

    private Tab tabClientConditions;

    private Tab tabProductCategories;

    private Tab tabPickingConfig;

    private Tab tabCollectionProfiles;

    private Tab tabReaddressing;

    private Tab tabAbout;
    /** fIM BLOCO DO NOVO COMPORTAMENTO DA TELA PRINCIPAL*/


    private OrderChargeFileController orderChargeFileController;

    private MapCollectController mapCollectController;

    //============================================================================
    //     Variáveis responsáveis por controlar a barra de controle da janela
    // ==========================================================================*/
    @FXML
    public HBox windowTitleBar;
    @FXML
    public Button closeButton;
    @FXML
    public Button maximizeButton;
    @FXML
    public Button minimizeButton;
    private double xOffset;
    private double yOffset;

    //============================================================================
    //  todo:   Variáveis responsáveis por controlar o redimencionamento da janela
    // ==========================================================================*/
    private ResizeDirection resizeDirection = ResizeDirection.NONE;
    private ResizeDirection activeResizeDirection = ResizeDirection.NONE;
    private static final double RESIZE_MARGIN = 6;
    private double resizeStartX;
    private double resizeStartY;

    private double initialStageX;
    private double initialStageY;

    private double initialStageWidth;
    private double initialStageHeight;



    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
    //------------Alão de arrastar a janela ao clicar e segurar na barra superior
        try {
            windowTitleBar.setOnMousePressed(event -> {
                if (resizeDirection != ResizeDirection.NONE) {
                    return;
                }
                xOffset = event.getSceneX();
                yOffset = event.getSceneY();
            });


            windowTitleBar.setOnMouseDragged(event -> {
                if (resizeDirection != ResizeDirection.NONE) {
                    return;
                }
                Stage stage = (Stage) windowTitleBar.getScene().getWindow();

                stage.setX(event.getScreenX() - xOffset);
                stage.setY(event.getScreenY() - yOffset);
            });

    //------------Ação de minimizar a janela -----------------------------------------

            minimizeButton.setOnAction(event -> {

                Stage stage = (Stage) minimizeButton.getScene().getWindow();

                stage.setIconified(true);
            });

    //-------------Ação de maximizar a janela -------------------------------------------
            maximizeButton.setOnAction(event -> toggleMaximize());

    //-----------------Ação de fechar a janela -------------------------------------------
            closeButton.setOnAction(event -> {
                try {
                    LastVisitedPalletStore lastVisitedPalletStore = new LastVisitedPalletStore();
                    lastVisitedPalletStore.clear();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                Stage stage = (Stage) closeButton.getScene().getWindow();

                stage.close();
            });

    //--------------Ações de redimencionar a janela ------------------------------------
            windowTitleBar.sceneProperty().addListener((obs, oldScene, newScene) -> {

                if (newScene != null) {

                    newScene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {

                        Stage stage = (Stage) newScene.getWindow();

                        resizeDirection = getResizeDirection(
                                event.getSceneX(),
                                event.getSceneY(),
                                newScene.getWidth(),
                                newScene.getHeight()
                        );

                        updateResizeCursor(newScene);
                    });

                    newScene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {

                        if (resizeDirection == ResizeDirection.NONE) {
                            return;
                        }

                        activeResizeDirection = resizeDirection;

                        Stage stage = (Stage) newScene.getWindow();

                        resizeStartX = event.getScreenX();
                        resizeStartY = event.getScreenY();

                        initialStageX = stage.getX();
                        initialStageY = stage.getY();

                        initialStageWidth = stage.getWidth();
                        initialStageHeight = stage.getHeight();
                    });

                    newScene.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {

                        Stage stage = (Stage) newScene.getWindow();

                        double deltaX = event.getScreenX() - resizeStartX;
                        double deltaY = event.getScreenY() - resizeStartY;

                        if (activeResizeDirection == ResizeDirection.EAST) {

                            double newWidth = initialStageWidth + deltaX;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setWidth(newWidth);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.SOUTH) {

                            double newHeight = initialStageHeight + deltaY;

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setHeight(newHeight);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.WEST) {

                            double newWidth = initialStageWidth - deltaX;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setX(initialStageX + deltaX);
                                stage.setWidth(newWidth);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.NORTH) {

                            double newHeight = initialStageHeight - deltaY;

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setY(initialStageY + deltaY);
                                stage.setHeight(newHeight);
                            }
                        }


                        if (activeResizeDirection == ResizeDirection.NORTH_WEST) {

                            double newWidth = initialStageWidth - deltaX;
                            double newHeight = initialStageHeight - deltaY;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setX(initialStageX + deltaX);
                                stage.setWidth(newWidth);
                            }

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setY(initialStageY + deltaY);
                                stage.setHeight(newHeight);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.NORTH_EAST) {

                            double newWidth = initialStageWidth + deltaX;
                            double newHeight = initialStageHeight - deltaY;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setWidth(newWidth);
                            }

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setY(initialStageY + deltaY);
                                stage.setHeight(newHeight);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.SOUTH_WEST) {

                            double newWidth = initialStageWidth - deltaX;
                            double newHeight = initialStageHeight + deltaY;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setX(initialStageX + deltaX);
                                stage.setWidth(newWidth);
                            }

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setHeight(newHeight);
                            }
                        }

                        if (activeResizeDirection == ResizeDirection.SOUTH_EAST) {

                            double newWidth = initialStageWidth + deltaX;
                            double newHeight = initialStageHeight + deltaY;

                            if (newWidth >= stage.getMinWidth()) {
                                stage.setWidth(newWidth);
                            }

                            if (newHeight >= stage.getMinHeight()) {
                                stage.setHeight(newHeight);
                            }
                        }
                    });



                    newScene.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
                        activeResizeDirection = ResizeDirection.NONE;
                    });
                }
            });

            initializeNodes();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void initializeNodes() throws IOException {
        comboBoxDataMode.getItems().add("Arquivo");
        comboBoxDataMode.getItems().add("Banco de dados");
        comboBoxDataMode.getSelectionModel().selectFirst();



        comboBoxDataMode.getSelectionModel()
                .selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {

                    System.out.println("Valor anterior: " + oldValue);
                    System.out.println("Novo valor: " + newValue);
                    try {
                        boolean banco = "Banco de dados".equals(newValue);
                        DataMode.setDatabaseMode(banco);
                        btnRefreshDb.setVisible(banco);
                        btnRefreshDb.setManaged(banco);

                        if (tabOrderCharge != null) {

                            loadOrderChargeView(newValue);

                        }

                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }



                });

    }

    private void loadOrderChargeView(String mode) throws IOException {
        FXMLLoader loader = new FXMLLoader(getClass().getResource(setDataModel(mode)));
        tabOrderCharge.setContent(loader.load());
        orderChargeFileController = loader.getController();
        orderChargeFileController.setOnMapsGenerated(this::showGeneratedMaps);

    }

    private void showGeneratedMaps(List<PickingMap> maps) {
        try {
            onOpenCollectMap();

            mapCollectController.showMaps(maps);
        } catch (IOException e) {
            ErrorAlert.showError("Erro ao abrir o mapa de coleta",
                    "Não foi possível abrir a tela do mapa de coleta.", e);
        }
    }

    private String setDataModel(String mode) throws IOException {
        String path = "/gui/OrderChargeFileView.fxml";
        switch (mode) {

            case "Arquivo", "Banco de dados" -> path = (
                    "/gui/OrderChargeFile.fxml"
            );

        }
        return path;

    }

    @FXML
    private void loadAbout() throws IOException {

        if (tabAbout == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/About.fxml"));

            tabAbout = loader.load();

            tabAbout.setClosable(true);

            tabAbout.setOnClosed(event -> tabAbout = null);

        }

        openTab(tabAbout);

    }

    //============================================================================
    // todo: Metodo responsável por controlar a maximização da janela
    // ==========================================================================*/
    private void toggleMaximize() {

        Stage stage = (Stage) maximizeButton.getScene().getWindow();

        stage.setMaximized(!stage.isMaximized());
    }


    //============================================================================
    // todo: Metodo responsável por método que identifica a região
    // ==========================================================================*/
    private ResizeDirection getResizeDirection(
            double mouseX,
            double mouseY,
            double width,
            double height
    ) {

        boolean left = mouseX <= RESIZE_MARGIN;
        boolean right = mouseX >= width - RESIZE_MARGIN;

        boolean top = mouseY <= RESIZE_MARGIN;
        boolean bottom = mouseY >= height - RESIZE_MARGIN;

        if (top && left) {
            return ResizeDirection.NORTH_WEST;
        }

        if (top && right) {
            return ResizeDirection.NORTH_EAST;
        }

        if (bottom && left) {
            return ResizeDirection.SOUTH_WEST;
        }

        if (bottom && right) {
            return ResizeDirection.SOUTH_EAST;
        }

        if (top) {
            return ResizeDirection.NORTH;
        }

        if (bottom) {
            return ResizeDirection.SOUTH;
        }

        if (left) {
            return ResizeDirection.WEST;
        }

        if (right) {
            return ResizeDirection.EAST;
        }

        return ResizeDirection.NONE;
    }


    //============================================================================
    // todo: Metodo responsável por Mapear direção → cursor
    // ==========================================================================*/
    private void updateResizeCursor(Scene scene) {

        switch (resizeDirection) {

            case NORTH:
            case SOUTH:
                scene.setCursor(Cursor.V_RESIZE);
                break;

            case EAST:
            case WEST:
                scene.setCursor(Cursor.H_RESIZE);
                break;

            case NORTH_WEST:
            case SOUTH_EAST:
                scene.setCursor(Cursor.NW_RESIZE);
                break;

            case NORTH_EAST:
            case SOUTH_WEST:
                scene.setCursor(Cursor.NE_RESIZE);
                break;

            default:
                scene.setCursor(Cursor.DEFAULT);
                break;
        }
    }



    /**
     * Refresh forçado do espelho: sem banco da empresa conectado,
     * importa das planilhas; com banco conectado, sincroniza dele.
     * Roda em segundo plano para não travar a tela.
     */
    @FXML
    public void onRefreshDbAction() {
        btnRefreshDb.setDisable(true);
        try {
            RefreshDbFlow flow = ExternalStockFactory.createRefreshFlow();
            flow.runAsync(
                    source -> {
                        DataMode.markStockChanged();
                        System.out.println("Espelho atualizado de: " + source);
                    },
                    Throwable::printStackTrace, () -> btnRefreshDb.setDisable(false));
        } catch (IOException e) {
            e.printStackTrace();
            btnRefreshDb.setDisable(false);
        }
    }

   //* INICIO BLOCO DE METODOS NOVOS NO NOVO VISUAL DA TELA*/
   private Tab newClosableTab(String title, Runnable onDestroy) {

       Tab tab = new Tab(title);

       tab.setClosable(true);

       tab.setOnClosed(event -> onDestroy.run());

       return tab;

   }

    private void openTab(Tab tab) {

        if (!tabPaneMain.getTabs().contains(tab)) {

            tabPaneMain.getTabs().add(tab);

        }

        tabPaneMain.getSelectionModel().select(tab);

    }

    @FXML
    public void onOpenOrderCharge() throws IOException {

        if (tabOrderCharge == null) {

            tabOrderCharge = newClosableTab("Ordem de Carga", () -> {

                tabOrderCharge = null;

                orderChargeFileController = null;

            });

            loadOrderChargeView(comboBoxDataMode.getValue());

        }

        openTab(tabOrderCharge);

    }

    @FXML
    public void onOpenCollectMap() throws IOException {

        if (tabCollectMap == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/MapCollectView.fxml"));

            tabCollectMap = newClosableTab("Mapa de coleta", () -> {

                tabCollectMap = null;

                mapCollectController = null;

            });

            tabCollectMap.setContent(loader.load());

            mapCollectController = loader.getController();

        }

        openTab(tabCollectMap);

    }

    @FXML
    public void onOpenClientConditions() throws IOException {

        if (tabClientConditions == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/ClientConditionsView.fxml"));

            tabClientConditions = newClosableTab("Condições de clientes", () -> {

                tabClientConditions = null;


            });

            tabClientConditions.setContent(loader.load());


        }

        openTab(tabClientConditions);

    }

    @FXML
    public void onOpenProductCategories() throws IOException {

        if (tabProductCategories == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/ProductCategoriesView.fxml"));

            tabProductCategories = newClosableTab("Categorias de produtos", () -> {

                tabProductCategories = null;


            });

            tabProductCategories.setContent(loader.load());


        }

        openTab(tabProductCategories);

    }

    @FXML
    public void onOpenPickingConfig() throws IOException {

        if (tabPickingConfig == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/PickingConfigView.fxml"));

            tabPickingConfig = newClosableTab("Configurações de picking", () -> {

                tabPickingConfig = null;

            });

            tabPickingConfig.setContent(loader.load());


        }

        openTab(tabPickingConfig);

    }

    @FXML
    public void onOpenCollectionProfiles() throws IOException {

        if (tabCollectionProfiles == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/CollectionProfilesView.fxml"));

            tabCollectionProfiles = newClosableTab("Perfis de coleta", () -> {

                tabCollectionProfiles = null;


            });

            tabCollectionProfiles.setContent(loader.load());



        }

        openTab(tabCollectionProfiles);

    }

    @FXML
    public void onOpenReaddressing() throws IOException {

        if (tabReaddressing == null) {

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/gui/readdressing/ReaddressingView.fxml"));

            tabReaddressing = newClosableTab("Reendereçamento", () -> tabReaddressing = null);

            tabReaddressing.setContent(loader.load());

        }

        openTab(tabReaddressing);

    }

    //* FIM BLOCO DE METODOS NOVOS NO NOVO VISUAL DA TELA*/
}
