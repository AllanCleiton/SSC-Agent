package com.allancleitonppma.sscagent.desktop.readdressing;

import com.allancleitonppma.sscagent.application.model.ChamberView;
import com.allancleitonppma.sscagent.application.model.ReaddressingSession;
import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.services.ReaddressingReportFormatter;
import com.allancleitonppma.sscagent.application.usecase.LoadChamberView;
import com.allancleitonppma.sscagent.desktop.util.DataMode;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqlitePalletReader;
import com.allancleitonppma.sscagent.infrastructure.config.JsonWarehouseLayoutRepository;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private final Map<Tab, ReaddressingSession> sessions = new HashMap<>();

    @FXML
    private ListView<String> movesList;

    @FXML
    public void initialize() {
        reload();
        chamberTabs.getSelectionModel().selectedItemProperty().addListener((observable, oldTab, newTab) -> {
                    ReaddressingSession session = newTab == null ? null : sessions.get(newTab);
                    if (session != null) {
                        refreshMoves(session);
                    }
        });

        chamberTabs.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                ReaddressingSession session = currentSession();
                if (session != null) {
                    java.util.Set<ChamberView.PositionKey> suspended =
                            session.suspendedPositions();
                    session.clearSuspended();
                    suspended.forEach(key -> refreshCells(session, key, key));
                }
            }
        });
    }

    @FXML
    public void onReloadAction() {
        reload();
    }

    private final Map<ReaddressingSession, List<StreetView>> streetsBySession = new HashMap<>();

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
        sessions.clear();

        for (ChamberView view : views) {
            ReaddressingSession session = new ReaddressingSession(view);
            Tab tab = new Tab(view.chamber().name());
            tab.setClosable(false);
            sessions.put(tab, session);
            tab.setContent(buildStreets(session));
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

    private ScrollPane buildStreets(ReaddressingSession session) {
        FlowPane streets = new FlowPane();
        streets.setHgap(8);
        streets.setVgap(8);
        streets.getStyleClass().add("readdressing-streets");

        List<StreetView> streetViews = new ArrayList<>();
        for (int street : session.view().chamber().streets()) {
            StreetView streetView = new StreetView();

            streetView.show(street, session, (from, to) -> {
                boolean done = session.moveOrSwap(from, to);
                if (done) {
                    refreshCells(session, from, to);
                    refreshMoves(session);
                }
                return done;
            }, (key, ctrl) -> onCellClicked(session, key, ctrl));

            streetViews.add(streetView);
            streets.getChildren().add(streetView);
        }
        streetsBySession.put(session, streetViews);

        ScrollPane scroll = new ScrollPane(streets);
        scroll.setFitToWidth(true);
        return scroll;
    }


    /**
     * Ctrl+clique suspende ou dessuspende o palete. Clique simples
     * desce o último suspenso para a célula vazia clicada.
     */
    private void onCellClicked(ReaddressingSession session,
                               ChamberView.PositionKey key, boolean ctrl) {
        if (ctrl) {
            if (session.toggleSuspended(key)) {
                refreshCells(session, key, key);
            }
            return;
        }
        ChamberView.PositionKey from = session.dropSuspended(key);
        if (from != null) {
            refreshCells(session, from, key);
            refreshMoves(session);
        }
    }
   /* private void refreshTab(ReaddressingSession session) {
        sessions.forEach((tab, candidate) -> {
            if (candidate == session) {
                double scrollValue = tab.getContent() instanceof ScrollPane old
                        ? old.getVvalue() : 0;
                ScrollPane rebuilt = buildStreets(session);
                rebuilt.setVvalue(scrollValue);
                tab.setContent(rebuilt);
            }
        });
    }*/

    private void refreshCells(ReaddressingSession session,
                              ChamberView.PositionKey from,
                              ChamberView.PositionKey to) {

        for (ChamberView.PositionKey key : List.of(from, to)) {

            for (StreetView streetView : streetsBySession.getOrDefault(session, List.of())) {

                PositionCellView cell = streetView.cell(key);

                if (cell != null) {
                    cell.show(key, session.palletsAt(key));
                    cell.markMoved(session.movedPositions().contains(key));

                    cell.markSuspended(session.suspendedPositions().contains(key));
                }
            }
        }
    }

    @FXML
    public void onUndoAction() {
        ReaddressingSession session = currentSession();
        if (session == null) {
            return;
        }
        java.util.Set<ChamberView.PositionKey> before =
                session.movedPositions();
        if (session.undo()) {
            refreshMoved(session, before);
        }
    }

    @FXML
    public void onClearAction() {
        ReaddressingSession session = currentSession();
        if (session == null) {
            return;
        }
        java.util.Set<ChamberView.PositionKey> before =
                session.movedPositions();
        session.clear();
        refreshMoved(session, before);
    }

    private ReaddressingSession currentSession() {
        Tab tab = chamberTabs.getSelectionModel().getSelectedItem();
        return tab == null ? null : sessions.get(tab);
    }

    private void refreshMoved(ReaddressingSession session,
                              java.util.Set<ChamberView.PositionKey> before) {
        java.util.Set<ChamberView.PositionKey> keys =
                new java.util.HashSet<>(before);
        keys.addAll(session.movedPositions());
        for (ChamberView.PositionKey key : keys) {
            for (StreetView streetView
                    : streetsBySession.getOrDefault(session, List.of())) {
                PositionCellView cell = streetView.cell(key);
                if (cell != null) {
                    cell.show(key, session.palletsAt(key));
                    cell.markMoved(session.movedPositions().contains(key));
                }
            }
        }
        refreshMoves(session);
    }

    private void refreshMoves(ReaddressingSession session) {
        movesList.getItems().setAll(session.moves().stream()
                .map(move -> move.productCode() + " · palete "
                        + move.palletId() + "\n"
                        + move.fromAddress() + " → " + move.toAddress())
                .toList());
        statusLabel.setText(session.moves().size()
                + " movimento(s) planejado(s)");
    }

    @FXML
    public void onReportAction() {
        ReaddressingSession session = currentSession();
        if (session == null || session.moves().isEmpty()) {
            statusLabel.setText("Nenhum movimento para relatar");
            return;
        }
        try {
            String report = new ReaddressingReportFormatter().format(
                    session.view().chamber().name(), session.moves());
            Path dir = Path.of("Impressao");
            Files.createDirectories(dir);
            String fileName = "reenderecamento-"
                    + session.view().chamber().code() + "-"
                    + LocalDateTime.now().format(
                    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    + ".txt";
            Path file = dir.resolve(fileName);
            Files.writeString(file, report);
            statusLabel.setText("Relatório gerado: " + file);
        } catch (Exception e) {
            statusLabel.setText("Erro ao gerar relatório: " + e.getMessage());
        }
    }


    @FXML
    public void onConfigureAction() {
        try {
            javafx.fxml.FXMLLoader loader = new javafx.fxml.FXMLLoader(
                    getClass().getResource(
                            "/gui/readdressing/AddressConfigView.fxml"));
            javafx.stage.Stage dialog = new javafx.stage.Stage();
            dialog.setTitle("Configuração de endereços");
            dialog.initModality(javafx.stage.Modality.APPLICATION_MODAL);
            dialog.setScene(new javafx.scene.Scene(loader.load()));
            dialog.showAndWait();
            dialog.setResizable(true);
            dialog.setMinWidth(720);
            dialog.setMinHeight(520);
            AddressConfigController config = loader.getController();
            if (config.saved()) {
                reload();
            }
        } catch (Exception e) {
            statusLabel.setText("Erro ao abrir configuração: "
                    + e.getMessage());
        }
    }
}