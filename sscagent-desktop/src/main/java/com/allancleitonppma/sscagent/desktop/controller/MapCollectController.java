package com.allancleitonppma.sscagent.desktop.controller;

import com.allancleitonppma.sscagent.application.ports.StockUpdate;
import com.allancleitonppma.sscagent.application.services.CollectionMapFormatter;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.desktop.util.DataMode;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.MirrorDatabase;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqlitePalletReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.sqlite.SqliteStockUpdater;
import com.allancleitonppma.sscagent.infrastructure.config.LastVisitedPalletStore;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;

import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelStockUpdater;
import javafx.concurrent.Task;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicBoolean;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeMap;

/**
 * Tela do mapa de coleta: cartões dos mapas gerados à esquerda e, ao
 * clicar num cartão, a matriz de câmaras/ruas à direita — todas as ruas
 * que têm o produto daquele cartão, com as posições ocupadas por outros
 * produtos visíveis, mas não selecionáveis.
 *
 * <p>Cores da matriz (CSS {@code MapaColetaView.css}): azul é a posição
 * original que o motor de geração selecionou e não apaga com as seleções
 * do usuário; verde é a seleção manual; vermelho é erro (quantidade
 * inválida, mais de um parcial ou total passando da meta). A classe roxa
 * {@code astar-selected} fica de lado por enquanto.</p>
 *
 * <p>Cada posição selecionável tem um campo de quantidade carregado com
 * o total de caixas do palete (no parcial original, com a quantidade a
 * retirar). Editar para menos torna a posição parcial — e só pode haver
 * <b>um</b> parcial, porque o {@link PickingMap} guarda um palete
 * parcial só ({@code palletToRemoveBoxes}/{@code quantityToRemove});
 * o modelo não muda. O botão <b>Aplicar ao mapa</b> bloqueia se o total
 * selecionado passar da quantidade (meta editável no campo Quantidade),
 * permite faltando mas avisa pedindo confirmação, e ao aplicar atualiza
 * o {@code PickingMap} e o cartão.</p>
 *
 * <p>Mapa coletado caixa a caixa (condição, sem paletes) mostra a matriz
 * com as posições originais em azul, mas não é editável por aqui: trocar
 * as caixas da condição por paletes mudaria o sentido do pedido.</p>
 */
public class MapCollectController implements Initializable {

    /**
     * Mesmo caminho fixo do Pallet.xls usado na geração
     * (OrderChargeFileController), enquanto não há seletor de arquivo.
     */
    private static final Path PALLET_FILE = Path.of("Data","Pallet.xls");

    @FXML
    private VBox paneMapCollect;
    @FXML
    private Label lbSelectedMap;
    @FXML
    private TextField txtQtdeRequired;
    @FXML
    private Label lbSelectedQuantity;
    @FXML
    private Label lbDifference;
    @FXML
    private Button btnLoadMatrix;
    @FXML
    private Button btnApplyMap;
    @FXML
    private Label lbChamberName;
    @FXML
    private Label lbStritName;

    @FXML
    private HBox paneAddressMap;

    @FXML private TextField txtSearchProduct;
    @FXML private ScrollPane scrollCards;

    @FXML private Label lblSearchCount;
    private final List<Integer> searchMatches = new ArrayList<>();
    private int searchPosition = -1;

    private final List<MapCollectNodeController> mapCollectNodeControllers =  new ArrayList<>();

    private List<PickingMap> maps = new ArrayList<>();

    /**
     * Etiquetas dos paletes que o motor selecionou em cada mapa, guardadas
     * na geração: é o azul que não apaga, mesmo depois de aplicar uma
     * seleção manual.
     */
    private final Map<Integer, Set<String>> originalPalletIdsByMap = new HashMap<>();

    /** Todos os paletes do estoque, lidos uma vez e reaproveitados. */
    private List<Pallet> stockPallets;

    private int selectedMapIndex = -1;
    private final List<PositionCell> cells = new ArrayList<>();

    private Map<String, Integer> reservedCache = Map.of();

    @FXML
    private Button btnPreviousStreet;
    @FXML
    private Button btnNextStreet;

    /** Ruas do carrossel: blocos prontos, um visível por vez. */
    private final List<VBox> streetBlocks = new ArrayList<>();
    private final List<String> streetNames = new ArrayList<>();
    private int currentStreetIndex = -1;

    @FXML
    private Button btnPrint;
    @FXML
    private Label lbPrintStatus;

    @FXML
    private HBox streetDots;


    private static final Path STOCKBOX_FILE =
            Path.of("Data", "StockBox.xls");

    private final AtomicBoolean printDone = new AtomicBoolean(false);


    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        txtQtdeRequired.textProperty().addListener((observable, oldValue, newValue) -> updateTotals());
        paneMapCollect.widthProperty().addListener((observable, oldValue, newValue) -> updateCardFontSize());
        updateTopBar(null);

        paneAddressMap.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                    if (event.getTarget() instanceof TextField) {
                        return;
                    }
                    if (event.getCode() == KeyCode.LEFT) {
                        onPreviousStreetAction();
                        event.consume();
                    } else if (event.getCode() == KeyCode.RIGHT) {
                        onNextStreetAction();
                        event.consume();
                    }
                });
            }
        });

    }

    /**
     * Mostra os mapas gerados, um cartão por mapa. O texto das posições
     * vem do {@link CollectionMapFormatter}: mapa comum sai no formato
     * compacto e mapa especial — pedido com condição ou cliente com
     * regra — sai com o cabeçalho de pedido especial.
     */
    public void showMaps(List<PickingMap> generatedMaps) throws IOException {
        stockPallets = null;
        this.maps = generatedMaps == null ? new ArrayList<>() : generatedMaps;
        paneMapCollect.getChildren().clear();
        paneAddressMap.getChildren().clear();
        mapCollectNodeControllers.clear();
        originalPalletIdsByMap.clear();
        selectedMapIndex = -1;
        cells.clear();
        printDone.set(false);
        if (btnPrint != null) {
            btnPrint.setDisable(maps.isEmpty());
        }
        if (lbPrintStatus != null) {
            lbPrintStatus.textProperty().unbind();
            lbPrintStatus.setText("Updates: 0  Falhas: 0");
            lbPrintStatus.setStyle("");
        }
        reservedCache = Map.of();

        for (int i = 0; i < maps.size(); i++) {
            PickingMap map = maps.get(i);
            Set<String> originalIds = new HashSet<>();
            for (Pallet pallet : map.getPallets()) {
                if (pallet != null && pallet.getPalletID() != null) {
                    originalIds.add(pallet.getPalletID().trim());
                }
            }
            originalPalletIdsByMap.put(i, originalIds);
            addMapCollect(i);
        }

        for (int i = 0; i < mapCollectNodeControllers.size(); i++) {
            int index = i;
            MapCollectNodeController controller =
                    mapCollectNodeControllers.get(i);
            controller.getThisToggle().selectedProperty().addListener(
                    (observable, oldValue, selected) -> {
                        if (selected) {
                            selectMap(index);
                        } else if (selectedMapIndex == index) {
                            selectedMapIndex = -1;
                            cells.clear();
                            paneAddressMap.getChildren().clear();
                            updateTopBar(null);
                        }
                    });
        }

        configToggleButtons();
        updateTopBar(null);

        updateCardFontSize();
    }

    private void addMapCollect(int index) throws IOException {
        FXMLLoader loader = new FXMLLoader(
                getClass().getResource("/gui/MapCollectNodeView.fxml"));
        ToggleButton toggleButton = loader.load();
        MapCollectNodeController controller = loader.getController();
        mapCollectNodeControllers.add(controller);
        paneMapCollect.getChildren().add(toggleButton);
        refreshCard(index);
    }

    /** Reescreve os labels do cartão a partir do PickingMap atual. */
    private void refreshCard(int index) {
        PickingMap map = maps.get(index);
        MapCollectNodeController controller =
                mapCollectNodeControllers.get(index);
        InterpretedOrder order = firstOrder(map);

        String product = order == null ? "?"
                : order.getEtiquetteCode() != null
                && !order.getEtiquetteCode().isBlank()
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
        }

        controller.getLbMapID().setText("Mapa: " + (index + 1));
        controller.getLbMapProduct().setText("Produto: " + product);
        controller.getLbQuantity().setText(planned + " Caixas");
        controller.getLbPending().setText(pending);
        controller.getLbCondition().setText(condition);
        controller.getLbMapPositions().setText(
                new CollectionMapFormatter().format(List.of(map)).trim());
    }

    // ------------------------------------------------------------------
    // Matriz de câmaras/ruas
    // ------------------------------------------------------------------

    private void selectMap(int index) {
        selectedMapIndex = index;
        rebuildReservedCache();
        PickingMap map = maps.get(index);
        int planned = map.getPallets().isEmpty()
                ? map.getBoxes().size() : map.getPlannedBoxes();
        txtQtdeRequired.setText(String.valueOf(map.getRequestedBoxes() != null ? map.getRequestedBoxes() : planned));
        buildMatrix(index);
        updateTopBar(map);
        updateTotals();
    }

    /** Botão Carregar: relê o Pallet.xls e remonta a matriz. */
    @FXML
    public void onLoadMatrixAction() {
        stockPallets = null;
        if (selectedMapIndex >= 0) {
            buildMatrix(selectedMapIndex);
            updateTotals();
        }
    }

    private List<Pallet> stockPallets() throws IOException {
        if (stockPallets == null) {
            stockPallets = new ImportPallet(DataMode.isDatabaseMode() ? new SqlitePalletReader(new MirrorDatabase(Path.of("Data", "espelho.db"))) : new ExcelLoaderPallet(PALLET_FILE)).palletLoadAll();
        }
        return stockPallets;
    }

    private void buildMatrix(int index) {
        paneAddressMap.getChildren().clear();
        cells.clear();
        PickingMap map = maps.get(index);
        String product = productCodeOf(map);
        boolean boxMap = map.getPallets().isEmpty() && !map.getBoxes().isEmpty();

        Set<String> originalIds = originalPalletIdsByMap.getOrDefault(index, Set.of());

        List<Pallet> stock;
        try {
            stock = stockPallets();
        } catch (IOException e) {
            paneAddressMap.getChildren().add(new Label("Não consegui ler o Pallet.xls: " + e.getMessage()));
            return;
        }

        // Paletes do mapa entram mesmo se não estiverem na leitura do
        // estoque (objeto original preservado, com as caixas dele).
        Map<String, Pallet> byId = new LinkedHashMap<>();
        for (Pallet pallet : stock) {
            if (pallet != null && pallet.getPalletID() != null) {
                byId.put(pallet.getPalletID().trim(), pallet);
            }
        }
        for (Pallet pallet : map.getPallets()) {
            if (pallet != null && pallet.getPalletID() != null) {
                byId.put(pallet.getPalletID().trim(), pallet);
            }
        }

        // Ruas que têm o produto do cartão.
        Map<String, List<Pallet>> streets = new TreeMap<>();
        for (Pallet pallet : byId.values()) {
            ParsedAddress address = parseAddress(pallet.getAddress());
            if (address == null) {
                continue;
            }
            if (product.equals(normalizeCode(pallet.getProductCode()))) {
                streets.computeIfAbsent( address.streetKey(), key -> new ArrayList<>() );
            }
        }
        for (Pallet pallet : byId.values()) {
            ParsedAddress address = parseAddress(pallet.getAddress());
            if (address == null || !streets.containsKey(address.streetKey())) {
                continue;
            }
            streets.get(address.streetKey()).add(pallet);
        }

        if (boxMap) {
            Label warning = new Label("Mapa coletado caixa a caixa " + "(condição): matriz só para consulta, sem edição.");
            warning.getStyleClass().add("matrix-warning");
            warning.setWrapText(true);
            paneAddressMap.getChildren().add(warning);
        }
        if (streets.isEmpty()) {
            paneAddressMap.getChildren().add(new Label("Nenhuma rua com o produto " + product + " no estoque."));
            lbChamberName.setText("Estoque");
            lbStritName.setText("");
            return;
        }

        Set<String> originalBoxPositions = new HashSet<>();
        if (boxMap) {
            for (StockBox box : map.getBoxes()) {
                ParsedAddress address = box == null
                        ? null : parseAddress(box.getAddress());
                if (address != null) {
                    originalBoxPositions.add(address.positionKey());
                }
            }
        }

        streetBlocks.clear();
        streetNames.clear();
        int startStreet = 0;
        int streetIndex = 0;
        for (List<Pallet> streetPallets : streets.values()) {
            ParsedAddress streetAddress = parseAddress(streetPallets.get(0).getAddress());

            streetNames.add("CAMARA " + pad(streetAddress.zone()) + "  RUA " + pad(streetAddress.street()));
            boolean enginePickedHere = streetPallets.stream().anyMatch(pallet -> pallet.getPalletID() != null && originalIds.contains(pallet.getPalletID().trim()));

            if (enginePickedHere && startStreet == 0) {
                startStreet = streetIndex;
            }

            streetBlocks.add(streetBlock(map, product, originalIds, originalBoxPositions, boxMap, streetPallets, streetIndex));

            streetIndex++;
        }
        showStreet(startStreet);
    }


    private void showStreet(int index) {
        if (streetBlocks.isEmpty()) {
            currentStreetIndex = -1;
            return;
        }
        currentStreetIndex = Math.max(0, Math.min(index, streetBlocks.size() - 1));
        paneAddressMap.getChildren().setAll(streetBlocks.get(currentStreetIndex));
        lbChamberName.setText(streetNames.get(currentStreetIndex));
        lbStritName.setText("Rua " + (currentStreetIndex + 1) + " de " + streetBlocks.size());
        btnPreviousStreet.setDisable(currentStreetIndex == 0);
        btnNextStreet.setDisable(currentStreetIndex == streetBlocks.size() - 1);

        refreshStreetDots();
    }

    private void refreshStreetDots() {
        streetDots.getChildren().clear();
        for (int i = 0; i < streetBlocks.size(); i++) {
            int street = i;
            boolean hasSelection = cells.stream().anyMatch(cell ->
                    cell.streetIndex == street && cell.sameProduct
                            && cell.button.isSelected());
            Label dot = new Label(hasSelection ? "●" : "○");
            dot.setStyle("-fx-text-fill: " + (hasSelection ? "#3D8BFF" : "#697585")
                    + "; -fx-font-size: " + (i == currentStreetIndex ? "16px" : "11px")
                    + "; -fx-cursor: hand;");
            dot.setOnMouseClicked(event -> showStreet(street));
            streetDots.getChildren().add(dot);
        }
    }

    @FXML
    public void onPreviousStreetAction() {
        showStreet(currentStreetIndex - 1);
    }

    @FXML
    public void onNextStreetAction() {
        showStreet(currentStreetIndex + 1);
    }

    private VBox streetBlock(PickingMap map, String product, Set<String> originalIds, Set<String> originalBoxPositions, boolean boxMap, List<Pallet> streetPallets, int streetIndex) {
        ParsedAddress streetAddress = parseAddress(streetPallets.get(0).getAddress());

        Label header = new Label("CAMARA " + pad(streetAddress.zone()) + "  RUA " + pad(streetAddress.street()));

        header.getStyleClass().add("matrix-header");

        Map<String, Pallet> byPosition = new HashMap<>();

        int maxLevel = 7;

        for (Pallet pallet : streetPallets) {
            ParsedAddress address = parseAddress(pallet.getAddress());
            if (address == null) {
                continue;
            }
            byPosition.put(address.level() + address.module(), pallet);
            maxLevel = Math.max(maxLevel, address.level());
        }

        GridPane grid = new GridPane();
        grid.getStyleClass().add("matrix-grid");
        grid.setHgap(6);
        grid.setVgap(6);

        // Grade centralizada com teto de largura: em janela menor
        // as colunas acompanham o painel; maximizada, param de
        // esticar em vez de virar células gigantes com o conteúdo
        // encostado na esquerda. Colunas mais estreitas e altura
        // mínima maior deixam cada posição mais quadrada.
        grid.setAlignment(javafx.geometry.Pos.CENTER);
        grid.setMaxWidth(288 );
        for (int col = 0; col < 3; col++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setMinWidth(88);
            column.setPrefWidth(88);
            column.setMaxWidth(88);
            column.setHgrow(Priority.ALWAYS);
            column.setFillWidth(true);
            grid.getColumnConstraints().add(column);
        }
        String[] modules = {"A", "B", "C"};
        for (int row = 0; row < maxLevel; row++) {
            int level = maxLevel - row;
            for (int col = 0; col < modules.length; col++) {
                String position = level + modules[col];
                Pallet pallet = byPosition.get(position);
                Node cell = pallet == null
                        ? emptyCell(position)
                        : positionCell(map, product, originalIds,
                        originalBoxPositions, boxMap,
                        pallet, position, streetIndex);
                grid.add(cell, col, row);
            }
        }

        header.setMaxWidth(288 );
        header.setAlignment(javafx.geometry.Pos.CENTER);
        VBox block = new VBox(4, header, grid);
        block.getStyleClass().add("street-block");
        block.setAlignment(javafx.geometry.Pos.TOP_CENTER);
        block.setFillWidth(true);
        block.setMaxWidth(288 );
        block.setPadding(new Insets(4, 0, 10, 0));
        return block;
    }

    private Node emptyCell(String position) {
        ToggleButton button = new ToggleButton(position + "\nvazio");
        button.setDisable(true);
        button.getStyleClass().addAll("stock-position", "empty-position");
        button.setMaxSize(88, Double.MAX_VALUE);
        button.setMinHeight(72);
        button.setPrefHeight(72);
        GridPane.setFillWidth(button, true);
        GridPane.setHgrow(button, Priority.ALWAYS);
        GridPane.setFillHeight(button, true);
        GridPane.setVgrow(button, Priority.ALWAYS);
        return button;
    }

    private Node positionCell(PickingMap map, String product, Set<String> originalIds, Set<String> originalBoxPositions, boolean boxMap, Pallet pallet, String position, int streetIndex) {
        boolean sameProduct = product.equals(normalizeCode(pallet.getProductCode()));

        ParsedAddress address = parseAddress(pallet.getAddress());

        boolean original = pallet.getPalletID() != null && originalIds.contains(pallet.getPalletID().trim());

        if (boxMap && address != null && originalBoxPositions.contains(address.positionKey())) {
            original = true;
        }

        boolean inMap = map.getPallets().stream().anyMatch(candidate ->
                candidate != null && pallet.getPalletID() != null && pallet.getPalletID().trim().equals(String.valueOf(candidate.getPalletID()).trim())
        );

        boolean partialOriginal = map.getPalletToRemoveBoxes() != null && pallet.getPalletID() != null && pallet.getPalletID().trim().equals(
                        String.valueOf(map.getPalletToRemoveBoxes().getPalletID()).trim()
                );

        int total = pallet.getExpectedBoxCount();
        int initialQuantity = partialOriginal && map.getQuantityToRemove() != null ? map.getQuantityToRemove() : total;

        Label title = new Label(position + "  " + normalizeCode(pallet.getProductCode()));

        title.getStyleClass().add("position-title");

        Label boxes = new Label(total + "cx  " + pallet.getDaysToExpire() + "d");

        TextField quantityField = new TextField(String.valueOf(initialQuantity));

        quantityField.getStyleClass().add("quantity-field");
        quantityField.setPrefWidth(52);
        quantityField.setMaxWidth(60);
        quantityField.setOnMouseClicked(event -> event.consume());

        title.setMaxWidth(Double.MAX_VALUE);
        boxes.setMaxWidth(Double.MAX_VALUE);
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        VBox content = new VBox(1, title, boxes, spacer, quantityField);
        ToggleButton button = new ToggleButton();
        button.setGraphic(content);
        button.getStyleClass().add("stock-position");
        button.setMaxSize(88, Double.MAX_VALUE);
        button.setMinHeight(72);
        button.setPrefHeight(72);
        GridPane.setFillWidth(button, true);
        GridPane.setHgrow(button, Priority.ALWAYS);
        GridPane.setFillHeight(button, true);
        GridPane.setVgrow(button, Priority.ALWAYS);
        button.setSelected(inMap && sameProduct && !boxMap);

        PositionCell cell = new PositionCell(pallet, button, quantityField, original, sameProduct, total, address, streetIndex);

        cells.add(cell);

        if (!sameProduct) {
            // Outro produto: aparece na matriz, mas não é selecionável.
            button.setDisable(true);
            button.getStyleClass().add("other-product");
            quantityField.setDisable(true);
        } else if (boxMap) {
            button.setDisable(true);
            quantityField.setDisable(true);
            if (original) {
                button.getStyleClass().add("original-selected");
            }
        } else {
            button.selectedProperty().addListener(
                    (observable, oldValue, selected) -> {
                        refreshCellStyle(cell);
                        updateTotals();
                    });
            quantityField.textProperty().addListener(
                    (observable, oldValue, newValue) -> updateTotals());
        }
        refreshCellStyle(cell);
        return button;
    }

    /**
     * Azul do motor não apaga: posição original fica azul mesmo
     * desmarcada (só esmaece). Seleção nova do usuário fica verde.
     */
    private void refreshCellStyle(PositionCell cell) {
        cell.button.getStyleClass().removeAll("original-selected", "original-removed", "manual-selected");
        if (cell.original) {
            cell.button.getStyleClass().add(cell.button.isSelected() ? "original-selected" : "original-removed");
        } else if (cell.button.isSelected()) {
            cell.button.getStyleClass().add("manual-selected");
        }
    }

    // ------------------------------------------------------------------
    // Totais, validação e Aplicar ao mapa
    // ------------------------------------------------------------------

    private void updateTopBar(PickingMap map) {
        if (lbSelectedMap != null) {
            lbSelectedMap.setText(map == null ? "MAPA: ----"
                    : String.format("MAPA: %04d", selectedMapIndex + 1));
        }
        if (btnApplyMap != null) {
            btnApplyMap.setDisable(map == null);
        }
    }

    private Integer parseQuantity(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int selectedQuantity(PositionCell cell) {
        Integer quantity = parseQuantity(cell.quantityField.getText());
        return quantity == null ? 0 : quantity;
    }

    private void rebuildReservedCache() {
        Map<String, Integer> reserved = new HashMap<>();
        for (int i = 0; i < maps.size(); i++) {
            if (i == selectedMapIndex) continue;
            PickingMap other = maps.get(i);
            for (Pallet pallet : other.getPallets()) {
                if (pallet == null || pallet.getPalletID() == null) continue;
                String id = pallet.getPalletID().trim();
                boolean partial = other.getPalletToRemoveBoxes() != null
                        && other.getPalletToRemoveBoxes().getPalletID() != null
                        && id.equals(other.getPalletToRemoveBoxes().getPalletID().trim());
                int quantity = partial && other.getQuantityToRemove() != null
                        ? other.getQuantityToRemove()
                        : pallet.getExpectedBoxCount();
                reserved.merge(id, quantity, Integer::sum);
            }
        }
        reservedCache = reserved;
    }

    private int reservedInOtherMaps(String palletId) {
        if (palletId == null) return 0;
        return reservedCache.getOrDefault(palletId.trim(), 0);
    }

    private int availableFor(PositionCell cell) {
        return cell.total - reservedInOtherMaps(cell.pallet.getPalletID());
    }

    private boolean cellHasError(PositionCell cell, int partialCount) {
        if (!cell.button.isSelected()) {
            return false;
        }
        Integer quantity = parseQuantity(cell.quantityField.getText());
        if (quantity == null || quantity <= 0 || quantity > availableFor(cell)) {
            return true;
        }
        // Só um parcial: o PickingMap guarda um palete parcial só.
        return quantity < cell.total && partialCount > 1;
    }

    private void updateTotals() {
        if (lbSelectedQuantity == null || lbDifference == null) {
            return;
        }
        Integer goal = parseQuantity(txtQtdeRequired.getText());
        int selected = 0;
        int partialCount = 0;
        for (PositionCell cell : cells) {
            if (cell.sameProduct && cell.button.isSelected()) {
                int quantity = selectedQuantity(cell);
                selected += quantity;
                if (quantity > 0 && quantity < cell.total) {
                    partialCount++;
                }
            }
        }
        boolean hasError = goal == null || goal < 0;
        for (PositionCell cell : cells) {
            boolean error = cell.sameProduct
                    && cellHasError(cell, partialCount);
            cell.button.getStyleClass().remove("error");
            if (error) {
                cell.button.getStyleClass().add("error");
                hasError = true;
            }
            refreshCellStyle(cell);
        }

        lbSelectedQuantity.setText(String.valueOf(selected));
        lbDifference.getStyleClass().removeAll(
                "difference-error", "difference-warning");
        boolean overGoal = goal != null && selected > goal;
        if (goal == null) {
            lbDifference.setText("inválida");
            lbDifference.getStyleClass().add("difference-error");
        } else if (overGoal) {
            lbDifference.setText("+" + (selected - goal) + "cx");
            lbDifference.getStyleClass().add("difference-error");
        } else if (selected < goal) {
            lbDifference.setText("-" + (goal - selected) + "cx");
            lbDifference.getStyleClass().add("difference-warning");
        } else {
            lbDifference.setText("0");
        }

        if (btnApplyMap != null) {
            PickingMap map = selectedMapIndex >= 0
                    ? maps.get(selectedMapIndex) : null;
            boolean boxMap = map != null && map.getPallets().isEmpty()
                    && !map.getBoxes().isEmpty();
            // Passando da meta ou com erro, o Aplicar bloqueia.
            btnApplyMap.setDisable(map == null || boxMap
                    || hasError || overGoal);
        }

        refreshStreetDots();
    }

    @FXML
    public void onPrintAction() {
        if (maps.isEmpty() || printDone.get()) {
            return;
        }

        TextInputDialog nameDialog = new TextInputDialog();
        nameDialog.setTitle("Imprimir mapas");
        nameDialog.setHeaderText("Nome do arquivo de impressão");
        nameDialog.setContentText("Nome:");
        Optional<String> answer = nameDialog.showAndWait();
        if (answer.isEmpty() || answer.get().isBlank()) {
            return;
        }
        String fileName = answer.get().trim()
                .replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!fileName.toLowerCase().endsWith(".txt")) {
            fileName += ".txt";
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Gerar " + fileName + " em Impressao/ e atualizar "
                        + "Pallet.xls e StockBox.xls com a baixa de "
                        + maps.size() + " mapas?",
                ButtonType.OK, ButtonType.CANCEL);
        confirm.setHeaderText("Imprimir e atualizar estoque");
        Optional<ButtonType> confirmed = confirm.showAndWait();
        if (confirmed.isEmpty() || confirmed.get() != ButtonType.OK) {
            return;
        }

        printDone.set(true);
        btnPrint.setDisable(true);

        String txtResult;
        try {
            Path folder = Path.of("Impressao");
            Files.createDirectories(folder);
            Path txt = folder.resolve(fileName);
            String text = new CollectionMapFormatter().format(maps);
            Files.writeString(txt, text, StandardCharsets.UTF_8);
            txtResult = "Txt gerado: " + txt.toAbsolutePath();
        } catch (IOException e) {
            txtResult = "Falha no txt: " + e.getMessage();
        }

        runStockUpdate(txtResult);
    }

    private void runStockUpdate(String txtResult) {
        List<PickingMap> toUpdate = new ArrayList<>(maps);
        StockUpdate updater = createStockUpdate();

        Task<List<String>> task = new Task<>() {
            @Override
            protected List<String> call() {
                List<String> failures = new ArrayList<>();
                int updates = 0;
                updateMessage("Updates: 0  Falhas: 0");
                for (int i = 0; i < toUpdate.size(); i++) {
                    Path palletSnapshot = null;
                    Path stockSnapshot = null;
                    try {
                        palletSnapshot = snapshot(Path.of("Data", "Pallet.xls"));
                        stockSnapshot = snapshot(STOCKBOX_FILE);
                        updater.applyMap(toUpdate.get(i));
                        updates++;
                        Files.deleteIfExists(palletSnapshot);
                        Files.deleteIfExists(stockSnapshot);
                    } catch (Exception e) {
                        failures.add("Mapa " + (i + 1) + ": " + e.getMessage());
                        try {
                            restore(palletSnapshot, Path.of("Data", "Pallet.xls"));
                            restore(stockSnapshot, STOCKBOX_FILE);
                            if (palletSnapshot != null) Files.deleteIfExists(palletSnapshot);
                            if (stockSnapshot != null) Files.deleteIfExists(stockSnapshot);
                        } catch (Exception rollbackError) {
                            failures.add("Mapa " + (i + 1)
                                    + ": rollback falhou, backups preservados: "
                                    + palletSnapshot + " e " + stockSnapshot);
                        }
                    }
                    updateMessage("Updates: " + updates + "  Falhas: " + failures.size());
                }

                if (updates > 0) {
                    DataMode.markStockChanged();
                }

                return failures;

            }
        };

        lbPrintStatus.textProperty().bind(task.messageProperty());
        task.messageProperty().addListener((observable, oldValue, newValue) -> {
            boolean hasFailure = newValue != null && !newValue.endsWith("Falhas: 0");
            lbPrintStatus.setStyle(hasFailure ? "-fx-text-fill: #E5484D;" : "");
        });

        task.setOnSucceeded(event -> {
            lbPrintStatus.textProperty().unbind();
            List<String> failures = task.getValue();

            StringBuilder report = new StringBuilder();
            report.append(txtResult).append("\n\n");
            report.append("Baixa: ").append(lbPrintStatus.getText());
            if (!failures.isEmpty()) {
                report.append("\n\nFalhas (").append(failures.size()).append("):");
                for (String failure : failures) {
                    report.append("\n\n  • ").append(failure);
                }
            }

            Alert alert = new Alert(failures.isEmpty()
                    ? Alert.AlertType.INFORMATION
                    : Alert.AlertType.WARNING);
            alert.setTitle("Impressão e baixa");
            alert.setHeaderText(failures.isEmpty()
                    ? "Tudo atualizado."
                    : "Atualizado com falhas.");

            javafx.scene.control.TextArea area =
                    new javafx.scene.control.TextArea(report.toString());
            area.setEditable(false);
            area.setWrapText(true);
            area.setPrefWidth(560);
            area.setPrefHeight(320);
            area.setStyle("-fx-font-family: 'Consolas'; -fx-font-size: 13px;");
            alert.getDialogPane().setContent(area);
            alert.showAndWait();
        });

        task.setOnFailed(event -> {
            lbPrintStatus.textProperty().unbind();
            lbPrintStatus.setText("Updates: ?  Falhas: ?");
            lbPrintStatus.setStyle("-fx-text-fill: #E5484D;");
            new Alert(Alert.AlertType.ERROR,
                    txtResult + "\nBaixa interrompida: "
                            + task.getException().getMessage(),
                    ButtonType.OK).showAndWait();
        });

        Thread thread = new Thread(task, "sscagent-stock-update");
        thread.setDaemon(true);
        thread.start();
    }

    private Path snapshot(Path file) throws IOException {
        Path copy = file.resolveSibling(file.getFileName() + ".snapshot");
        Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
        return copy;
    }

    private void restore(Path snapshot, Path file) throws IOException {
        if (snapshot != null && Files.exists(snapshot)) {
            Files.copy(snapshot, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @FXML
    public void onApplyMapAction() {
        if (selectedMapIndex < 0) {
            return;
        }
        PickingMap map = maps.get(selectedMapIndex);
        Integer goal = parseQuantity(txtQtdeRequired.getText());
        if (goal == null) {
            return;
        }

        List<PositionCell> chosen = new ArrayList<>();
        int selected = 0;
        int partialCount = 0;
        for (PositionCell cell : cells) {
            if (cell.sameProduct && cell.button.isSelected()) {
                chosen.add(cell);
                selected += selectedQuantity(cell);
                if (selectedQuantity(cell) < cell.total) {
                    partialCount++;
                }
            }
        }
        if (partialCount > 1 || selected > goal) {
            updateTotals();
            return;
        }

        for (PositionCell cell : chosen) {
            int available = availableFor(cell);
            if (selectedQuantity(cell) > available) {
                new Alert(Alert.AlertType.ERROR,
                        "Palete já reservado em outro mapa. Neste só cabem "
                                + Math.max(available, 0) + "cx.",
                        ButtonType.OK).showAndWait();
                updateTotals();
                return;
            }
        }

        if (selected < goal) {
            Alert warning = new Alert(Alert.AlertType.CONFIRMATION,
                    "Faltam " + (goal - selected) + "cx para a quantidade "
                            + "pedida (" + goal + "cx). Aplicar assim mesmo?",
                    ButtonType.OK, ButtonType.CANCEL);
            warning.setHeaderText("Quantidade menor que a pedida");
            Optional<ButtonType> answer = warning.showAndWait();
            if (answer.isEmpty() || answer.get() != ButtonType.OK) {
                return;
            }
        }

        chosen.sort(Comparator
                .comparingInt((PositionCell cell) -> cell.address.zone())
                .thenComparingInt(cell -> cell.address.street())
                .thenComparingInt(cell -> cell.address.level())
                .thenComparing(cell -> cell.address.module()));

        map.getPallets().clear();
        Pallet partial = null;
        Integer partialQuantity = null;
        for (PositionCell cell : chosen) {
            map.getPallets().add(cell.pallet);
            if (selectedQuantity(cell) < cell.total) {
                partial = cell.pallet;
                partialQuantity = selectedQuantity(cell);
            }
        }
        map.setPalletToRemoveBoxes(partial);
        map.setQuantityToRemove(partialQuantity);
        map.setPlannedBoxes(selected);
        map.orderSatisfied();
        try {
            new LastVisitedPalletStore().updateAndSave(maps);
        } catch (IOException e) {
            new Alert(Alert.AlertType.WARNING, "Mapa aplicado, mas não consegui salvar o último palete: " + e.getMessage(), ButtonType.OK).showAndWait();
        }

        rebuildReservedCache();

        refreshCard(selectedMapIndex);
        updateTopBar(map);
        updateTotals();
    }

    // ------------------------------------------------------------------
    // Apoio
    // ------------------------------------------------------------------

    private InterpretedOrder firstOrder(PickingMap map) {
        return map.getOrders() == null || map.getOrders().isEmpty()
                ? null : map.getOrders().get(0);
    }

    private String productCodeOf(PickingMap map) {
        InterpretedOrder order = firstOrder(map);
        if (order == null) {
            return "";
        }
        String code = order.getEtiquetteCode() != null
                && !order.getEtiquetteCode().isBlank()
                ? order.getEtiquetteCode() : order.getProduct();
        return normalizeCode(code);
    }

    /** "11.046,00" (formato da planilha) vira "11046". */
    private String normalizeCode(String code) {
        if (code == null) {
            return "";
        }
        String trimmed = code.trim();
        if (trimmed.matches("[\\d.,]+")) {
            String digits = trimmed.replaceAll("\\D", "");
            if ((trimmed.contains(",") || trimmed.contains("."))
                    && digits.endsWith("00")) {
                digits = digits.substring(0, digits.length() - 2);
            }
            return digits;
        }
        return trimmed;
    }

    private String pad(int number) {
        return String.format("%02d", number);
    }

    private int numberIn(String value) {
        if (value == null) {
            return 0;
        }
        String digits = value.replaceAll("\\D", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    private ParsedAddress parseAddress(Address address) {
        if (address == null) {
            return null;
        }
        int zone = numberIn(address.getZone());
        int street = numberIn(address.getStreet());
        int level = numberIn(address.getLevel());
        String module = address.getModule() == null
                ? null : address.getModule().trim().toUpperCase();
        if ((zone == 0 || street == 0 || level == 0
                || module == null || module.isBlank())
                && address.getOriginal() != null) {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("(?i)CAM\\s*(\\d+)\\s*R\\s*(\\d+)\\s*A\\s*(\\d+)\\s*([A-C])")
                    .matcher(address.getOriginal().trim());
            if (matcher.matches()) {
                if (zone == 0) {
                    zone = Integer.parseInt(matcher.group(1));
                }
                if (street == 0) {
                    street = Integer.parseInt(matcher.group(2));
                }
                if (level == 0) {
                    level = Integer.parseInt(matcher.group(3));
                }
                if (module == null || module.isBlank()) {
                    module = matcher.group(4).toUpperCase();
                }
            }
        }
        if (zone == 0 || street == 0 || level == 0
                || module == null || module.isBlank()) {
            return null;
        }
        return new ParsedAddress(zone, street, level, module);
    }

    private record ParsedAddress(int zone, int street, int level, String module) {
        String streetKey() {
            return zone + "|" + street;
        }

        String positionKey() {
            return zone + "|" + street + "|" + level + module;
        }
    }

    private static final class PositionCell {
        private final Pallet pallet;
        private final ToggleButton button;
        private final TextField quantityField;
        private final boolean original;
        private final boolean sameProduct;
        private final int total;
        private final ParsedAddress address;
        private final int streetIndex;

        private PositionCell(Pallet pallet, ToggleButton button,
                             TextField quantityField, boolean original,
                             boolean sameProduct, int total,
                             ParsedAddress address, int streetIndex) {
            this.pallet = pallet;
            this.button = button;
            this.quantityField = quantityField;
            this.original = original;
            this.sameProduct = sameProduct;
            this.total = total;
            this.address = address;
            this.streetIndex = streetIndex;
        }
    }

    private void configToggleButtons() {
        for (Node node : paneMapCollect.getChildren()) {
            if (node instanceof ToggleButton button) {
                button.selectedProperty().addListener(
                        (observable, oldValue, selected) -> {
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

    /**
     * Busca um cartão pelo código do produto (apontamento ou Sankhya).
     *
     * <p>Ao pressionar Enter no campo de busca, rola a lista de cartões
     * até o próximo mapa do código digitado e já o seleciona, carregando
     * a matriz dele. Pressionar Enter de novo avança para o próximo
     * cartão do mesmo código, voltando ao primeiro depois do último.
     * Código vazio ou sem mapa correspondente não faz nada.</p>
     */
    @FXML
    private void onSearchProductAction() {
        String code = txtSearchProduct.getText().trim();
        searchMatches.clear();
        for (int i = 0; i < maps.size(); i++) {
            InterpretedOrder order = firstOrder(maps.get(i));
            if (order != null && (code.equals(order.getEtiquetteCode()) || code.equals(order.getProduct()))) {
                searchMatches.add(i);
            }
        }
        searchPosition = -1;
        goToSearchMatch(1);
    }

    @FXML
    private void onSearchNextAction() {
        goToSearchMatch(1);
    }

    @FXML
    private void onSearchPreviousAction() {
        goToSearchMatch(-1);
    }

    private void goToSearchMatch(int direction) {
        if (searchMatches.isEmpty()) {
            lblSearchCount.setText("0/0");
            return;
        }
        searchPosition = Math.floorMod(searchPosition + direction, searchMatches.size());

        int index = searchMatches.get(searchPosition);

        lblSearchCount.setText((searchPosition + 1) + "/" + searchMatches.size());

        liberarTodos();
        for (int i = 0; i < mapCollectNodeControllers.size(); i++) {
            if (i != index) {
                mapCollectNodeControllers.get(i)
                        .getThisToggle().setSelected(false);
            }
        }
        var card = paneMapCollect.getChildren().get(index);
        double content = paneMapCollect.getHeight()
                - scrollCards.getViewportBounds().getHeight();
        if (content > 0) {
            scrollCards.setVvalue(
                    Math.min(1, card.getBoundsInParent().getMinY() / content));
        }
        mapCollectNodeControllers.get(index)
                .getThisToggle().setSelected(true);
    }

    private void updateCardFontSize() {
        double width = paneMapCollect.getWidth();
        if (width <= 0) {
            return;
        }
        double size = Math.max(8, Math.min(14, width / 42.0));
        for (MapCollectNodeController controller : mapCollectNodeControllers) {
            controller.getLbMapPositions().setStyle(
                    "-fx-font-size: " + size + "px;");
        }
    }

    private StockUpdate createStockUpdate() {
        if (DataMode.isDatabaseMode()) {
            return new SqliteStockUpdater(new MirrorDatabase(
                    Path.of("Data", "espelho.db")));
        }
        return new ExcelStockUpdater(
                Path.of("Data", "Pallet.xls"), STOCKBOX_FILE);
    }
}
