package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.services.CollectionMapFormatter;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

public class MapCollectController implements Initializable {
    @FXML
    private VBox paneMapCollect;
    @FXML
    private TextField txtQtdeRequired;
    @FXML
    private VBox paneAddressMap;


    private List<MapCollectNodeController> mapCollectNodeControllers = new ArrayList<>();


    private void addMapCollect(String mapId, String product, String quantity, String lbPending, String lbCondition, String lbMapPositions) throws IOException {

        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/gui/MapCollectNodeView.fxml")
        );

        ToggleButton toggleButton = loader.load();

        MapCollectNodeController controller = loader.getController();

        controller.getLbMapID().setText(mapId);
        controller.getLbMapProduct().setText(product);
        controller.getLbQuantity().setText(quantity);
        controller.getLbPending().setText(lbPending);
        controller.getLbCondition().setText(lbCondition);
        controller.getLbMapPositions().setText(lbMapPositions);


        mapCollectNodeControllers.add(controller);

        paneMapCollect.getChildren().add(toggleButton);

    }


    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
    }

    /**
     * Mostra os mapas gerados, um cartão por mapa. O texto das posições
     * vem do {@link CollectionMapFormatter}: mapa comum sai no formato
     * compacto de sempre e mapa especial — pedido com condição ou
     * cliente com regra — sai com o cabeçalho de pedido especial
     * (sequência, cliente, condição/regra) e a validade por posição,
     * para o pessoal da coleta física saber de quem são as caixas.
     */
    public void showMaps(List<PickingMap> maps) throws IOException {
        paneMapCollect.getChildren().clear();
        paneAddressMap.getChildren().clear();
        mapCollectNodeControllers.clear();

        CollectionMapFormatter formatter = new CollectionMapFormatter();
        int numero = 1;

        for (PickingMap map : maps) {
            InterpretedOrder order = map.getOrders().isEmpty() ? null : map.getOrders().get(0);

            String product = order == null ? "?"
                    : order.getEtiquetteCode() != null && !order.getEtiquetteCode().isBlank()
                    ? order.getEtiquetteCode() : order.getProduct();

            int planned = map.getPallets().isEmpty()
                    ? map.getBoxes().size() : map.getPlannedBoxes();

            String pending = "";
            if (map.getRequestedBoxes() == null && map.getBoxes().isEmpty()) {
                pending = "sem caixa de referência";
            } else if (map.getRequestedBoxes() != null
                    && planned < map.getRequestedBoxes()) {
                pending = "faltam " + (map.getRequestedBoxes() - planned) + "cx";
            } else if (map.getDeficit() != null && map.getDeficit() > 0) {
                pending = "faltam " + map.getDeficit().intValue() + "cx";
            }

            String condition = "";
            if (order != null && order.getCondition() != null
                    && !order.getCondition().isBlank()
                    && !order.getCondition().equals("null")) {
                condition = order.getCondition();
            } else if (map.getClientRuleDescription() != null
                    && !map.getClientRuleDescription().isBlank()) {
                condition = "Regra do cliente: " + map.getClientRuleDescription();
            }

            addMapCollect(
                    "Mapa: " + numero++,
                    "Produto: " + product,
                    planned + " Caixas",
                    pending,
                    condition,
                    formatter.format(List.of(map)).trim()
            );
        }

        for (MapCollectNodeController controller : mapCollectNodeControllers) {
            controller.getThisToggle().selectedProperty().addListener(
                    (observable, oldValue, selected) -> {
                        if (selected) {
                            for (AllocationPositionController allocationPositionController : controller.getPositonsAddress()) {
                                paneAddressMap.getChildren().add(allocationPositionController.getAllocationProduct());
                            }
                            System.out.println("Selecionado");
                        } else {
                            System.out.println("Desmarcado");
                            paneAddressMap.getChildren().clear();
                        }
                    }
            );
        }

        configToggleButtons();
    }


    private void configToggleButtons() {
        for (Node node : paneMapCollect.getChildren()) {
            if (node instanceof ToggleButton button) {
                button.selectedProperty().addListener((obs, oldValue, selected) -> {
                    if (selected) {
                        bloquearOutros(button);

                    } else {
                        liberarTodos();

                    }
                });
            }
        }


    }


    /*===========================================================
        Bloqueia toggleButton para não ser possivel precionalo
    * ==========================================================*/
    private void bloquearOutros(ToggleButton selecionado) {

        for (Node node : paneMapCollect.getChildren()) {

            if (node instanceof ToggleButton button) {

                if (button != selecionado) {
                    button.setDisable(true);
                }
            }
        }
    }

    /*===========================================================
        Desbloqueia toggleButton para ser possivel precionalo
    * ==========================================================*/
    private void liberarTodos() {

        for (Node node : paneMapCollect.getChildren()) {

            if (node instanceof ToggleButton button) {
                button.setDisable(false);
            }
        }
    }

}
