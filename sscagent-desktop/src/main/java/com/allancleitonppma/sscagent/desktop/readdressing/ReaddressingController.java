package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.usecase.LoadChamberView;
import com.allancleitonppma.sscagent.desktop.util.DataMode;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqlitePalletReader;
import com.allancleitonppma.sscagent.infrastructure.config.JsonWarehouseLayoutRepository;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.FlowPane;

import java.nio.file.Path;
import java.util.List;

/**
 * Tela de reendereçamento: uma aba por câmara, ruas em
 * grade. Controller magra: quem monta a visão é o caso de
 * uso LoadChamberView.
 */
public class ReaddressingController {

    @FXML
    private TabPane chamberTabs;

    @FXML
    private Label statusLabel;

    @FXML
    private Label warningLabel;

    @FXML
    public void initialize() {
        reload();
    }

    @FXML
    public void onReloadAction() {
        reload();
    }

    private void reload() {
        statusLabel.setText("Carregando posições...");
        warningLabel.setText("");

        Task<List<ChamberView>> task = new Task<>() {
            @Override
            protected List<ChamberView> call() throws Exception {
                JsonWarehouseLayoutRepository repository =
                        new JsonWarehouseLayoutRepository();
                WarehouseLayout layout = repository.loadLayout();
                LoadChamberView loadChamberView = new LoadChamberView(
                        repository, createPalletReader());

                return layout.chambers().stream()
                        .map(chamber -> {
                            try {
                                return loadChamberView.load(chamber.code());
                            } catch (Exception e) {
                                throw new IllegalStateException(e);
                            }
                        })
                        .toList();
            }
        };

        task.setOnSucceeded(event -> show(task.getValue()));
        task.setOnFailed(event -> {
            statusLabel.setText("Erro ao carregar posições");
            warningLabel.setText(String.valueOf(task.getException()));
        });

        Thread thread = new Thread(task, "readdressing-load");
        thread.setDaemon(true);
        thread.start();
    }

    private PalletReader createPalletReader() throws Exception {
        if (DataMode.isDatabaseMode()) {
            return new SqlitePalletReader(
                    new MirrorDatabase(Path.of("Data", "espelho.db")));
        }
        return new ExcelLoaderPallet(Path.of("Data", "Pallet.xls"));
    }

    private void show(List<ChamberView> views) {
        chamberTabs.getTabs().clear();

        for (ChamberView view : views) {
            FlowPane streets = new FlowPane();
            streets.setHgap(8);
            streets.setVgap(8);
            streets.getStyleClass().add("readdressing-streets");

            for (int street : view.chamber().streets()) {
                StreetView streetView = new StreetView();
                streetView.show(street, view);
                streets.getChildren().add(streetView);
            }

            ScrollPane scroll = new ScrollPane(streets);
            scroll.setFitToWidth(true);

            Tab tab = new Tab(view.chamber().name(), scroll);
            tab.setClosable(false);
            chamberTabs.getTabs().add(tab);
        }

        int outside = views.stream()
                .mapToInt(view -> view.outsideLayout().size())
                .max()
                .orElse(0);
        statusLabel.setText("Posições carregadas");
        warningLabel.setText(outside == 0 ? ""
                : outside + " palete(s) sem endereço ou fora da "
                + "estrutura configurada");
    }
}