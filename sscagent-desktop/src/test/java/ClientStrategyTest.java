
import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.pickingStrategies.ClientStrategy;
import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import com.allancleitonppma.sscagent.application.usecase.GenerateCollectionMap;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Coleta da ClientStrategy: a coleta padrão varejo/atacado com a
 * validade mínima do percentual do cliente no lugar das frações
 * globais (1/3 e 2/3 da PickingConfig).
 *
 * <p>Sem planilha: importadores fake em memória, no mesmo padrão do
 * GenerateCollectionMapTest. Produto de referência: 5020 na categoria
 * bacon, vida útil de 90 dias, caixa de 10 kg — percentual de 80% vira
 * mínimo de 72 dias a vencer, bem acima dos 30 dias do 1/3 global.</p>
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote (o desktop já tem JUnit e enxerga todos os módulos).</p>
 */
class ClientStrategyTest {

    private static final PickingConfig CONFIG =
            new PickingConfig(7, 10, 100, 10.0, 1, 3, 2, 3);

    private static final long CLIENTE_ID = 30895L;

    // ---------- estoque fake ----------

    private static class EstoqueFake implements PalletReader, StockBoxReader {
        final List<Pallet> pallets = new ArrayList<>();
        final List<StockBox> boxes = new ArrayList<>();

        EstoqueFake palete(String id, String produto, String endereco,
                           int peso, int caixas, int dias) {
            Address address = new Address(endereco, null, null, null, null, peso);
            pallets.add(new Pallet(id, produto, produto, produto,
                    "Fechado", address, caixas, dias));
            for (int i = 0; i < caixas; i++) {
                StockBox box = new StockBox();
                box.address = address;
                box.palletId = id;
                box.productCode = produto;
                box.packages = 0;
                box.NetWeight = 10.0;
                box.daysToExpiry = dias;
                box.productionDate = LocalDate.of(2026, 1, 1);
                box.expirationDate = box.productionDate.plusDays(90);
                boxes.add(box);
            }
            return this;
        }

        @Override
        public Pallet palletLoad(String idPallet) {
            return pallets.stream()
                    .filter(p -> p.getPalletID().equals(idPallet))
                    .findFirst().orElse(null);
        }

        @Override
        public List<Pallet> palletLoadAll(String code) {
            return pallets.stream()
                    .filter(p -> p.getProductCode().equals(code)).toList();
        }

        @Override
        public List<Pallet> palletLoadAll() {
            return List.copyOf(pallets);
        }

        @Override
        public StockBox StockBoxLoad(String idStockBox) {
            return null;
        }

        @Override
        public List<StockBox> StockBoxLoadAll(String code) {
            return boxes.stream()
                    .filter(b -> b.productCode.equals(code)).toList();
        }

        @Override
        public List<StockBox> loadAllForPallet(String idPallet) {
            return boxes.stream()
                    .filter(b -> b.palletId.equals(idPallet)).toList();
        }

        /**
         * @return
         * @throws IOException
         */
        @Override
        public List<StockBox> loadAllBoxes() throws IOException {
            return List.of();
        }
    }

    // ---------- montagem ----------

    private ProductCategory bacon(Integer shelfLife, String... produtos) {
        ProductCategory categoria = new ProductCategory("bacon", shelfLife);
        categoria.getProductsContents().addAll(List.of(produtos));
        return categoria;
    }

    /** Cliente com percentual só na categoria bacon (sem geral). */
    private ClientCondition clienteSoCategoria(int percentualBacon) {
        ClientCondition cliente =
                new ClientCondition(CLIENTE_ID, "Cliente teste", false, null);
        cliente.getShippingConditions()
                .put(new ProductCategory("bacon", 90), percentualBacon);
        return cliente;
    }

    private PickingMap gerarCliente(EstoqueFake estoque,
                                    ClientCondition cliente,
                                    List<ProductCategory> categorias,
                                    String ultimoPalete,
                                    InterpretedOrder pedido) throws IOException {
        ClientStrategy estrategia = new ClientStrategy(
                CONFIG, cliente, categorias, Set.of(), ultimoPalete);
        return estrategia.generated(pedido,
                new ImportPallet(estoque), new ImportStockBox(estoque));
    }

    private InterpretedOrder pedido(String produto, double kg) {

        return new InterpretedOrder(produto, kg, null, "1", null, null, CLIENTE_ID, produto);

    }

    private List<String> ids(PickingMap map) {
        return map.getPallets().stream().map(Pallet::getPalletID).toList();
    }

    /** Palete velho fácil (50 dias) na frente, palete de 80 dias atrás. */
    private EstoqueFake estoqueVarejo() {
        return new EstoqueFake()
                .palete("P-FACIL-VELHO", "5020", "CAM01R01A01A", 1, 50, 50)
                .palete("P-80", "5020", "CAM01R01A02A", 2, 50, 80);
    }

    // ---------- cenários ----------

    @Test
    void varejoMinimoDoClienteBarraPaleteQueGlobalAceitaria() throws Exception {
        // Bacon 90 dias, 80% -> mínimo de 72 dias. O palete fácil de
        // 50 dias passaria no 1/3 global (30 dias) e seria o primeiro
        // pela facilidade, mas o mínimo do cliente barra: pega o de 80.
        PickingMap map = gerarCliente(estoqueVarejo(),
                clienteSoCategoria(80), List.of(bacon(90, "5020")), null,
                pedido("5020", 10));

        assertEquals(1, map.getRequestedBoxes());
        assertEquals(1, map.getPlannedBoxes());
        assertEquals(List.of("P-80"), ids(map));
        assertEquals("P-80", map.getPalletToRemoveBoxes().getPalletID());
        assertEquals(1, map.getQuantityToRemove());
        assertTrue(map.isOrderSatisfied());
        assertTrue(map.getBoxes().isEmpty());
    }

    @Test
    void varejoUltimoPaletePrimeiroSemReaplicarMinimo() throws Exception {
        // Último palete de 50 dias (abaixo dos 72 do cliente) continua
        // sendo pego primeiro, sem reaplicar o mínimo — padrão da
        // StandardStrategy. Sem ele, o fácil de 80 dias venceria.
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-FACIL-80", "5020", "CAM01R01A01A", 1, 50, 80)
                .palete("P-ULTIMO", "5020", "CAM01R01A05A", 5, 50, 50);

        PickingMap map = gerarCliente(estoque,
                clienteSoCategoria(80), List.of(bacon(90, "5020")), "P-ULTIMO",
                pedido("5020", 10));

        assertEquals(List.of("P-ULTIMO"), ids(map));
        assertEquals(1, map.getPlannedBoxes());
    }

    @Test
    void atacadoParcialMaisNovoERuaBase() throws Exception {
        // Atacado (120 caixas) com mínimo do cliente de 72 dias.
        // Rua 1 é a base (100 caixas elegíveis): 75 e 85 dias. Rua 2
        // tem palete de 73 dias — mais velho que o mais velho da base,
        // mas não 16% mais velho (limite 63), então não fura a fila:
        // entra depois da rua base. O parcial é o mais novo dos pegos
        // (85 dias, 20 caixas), não o último do plano.
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-R1-75", "5020", "CAM01R01A01A", 1, 50, 75)
                .palete("P-R1-85", "5020", "CAM01R01A02A", 2, 50, 85)
                .palete("P-R2-73", "5020", "CAM01R02A01A", 1, 50, 73);

        PickingMap map = gerarCliente(estoque,
                clienteSoCategoria(80), List.of(bacon(90, "5020")), null,
                pedido("5020", 1200));

        assertEquals(120, map.getRequestedBoxes());
        assertEquals(120, map.getPlannedBoxes());
        assertEquals(List.of("P-R2-73", "P-R1-75", "P-R1-85"), ids(map));
        assertEquals("P-R1-85", map.getPalletToRemoveBoxes().getPalletID());
        assertEquals(20, map.getQuantityToRemove());
        assertTrue(map.isOrderSatisfied());
        assertTrue(map.getBoxes().isEmpty());
    }

    @Test
    void conditionAllLigadoIgnoraMapaPorCategoria() throws Exception {
        // conditionAll ligado: vale o geral de 50% (mínimo 45 dias) e
        // o mapa (bacon 80% -> 72) é ignorado. O palete fácil de 50
        // dias entra — se o mapa valesse, ele ficaria fora.
        ClientCondition cliente =
                new ClientCondition(CLIENTE_ID, "Cliente teste", true, 50);
        cliente.getShippingConditions()
                .put(new ProductCategory("bacon", 90), 80);

        PickingMap map = gerarCliente(estoqueVarejo(),
                cliente, List.of(bacon(90, "5020")), null,
                pedido("5020", 10));

        assertEquals(List.of("P-FACIL-VELHO"), ids(map));
        assertEquals(1, map.getPlannedBoxes());
    }

    @Test
    void conditionAllDesligadoUsaCategoriaENaoGeral() throws Exception {
        // conditionAll desligado: a categoria manda (80% -> 72 dias),
        // o geral de 50% (45 dias) é só reserva. O palete fácil de 50
        // dias fica fora mesmo passando no geral.
        ClientCondition cliente =
                new ClientCondition(CLIENTE_ID, "Cliente teste", false, 50);
        cliente.getShippingConditions()
                .put(new ProductCategory("bacon", 90), 80);

        PickingMap map = gerarCliente(estoqueVarejo(),
                cliente, List.of(bacon(90, "5020")), null,
                pedido("5020", 10));

        assertEquals(List.of("P-80"), ids(map));
        assertEquals(1, map.getPlannedBoxes());
    }

    @Test
    void categoriaAusenteCaiNoPercentualGeralSobreDiasProd() throws Exception {
        // Produto 3902 sem categoria cadastrada: percentual geral de
        // 80% sobre os Dias Prod da caixa de referência (90) -> mínimo
        // de 72 dias, mesmo com o mapa apontando bacon para 10%.
        ClientCondition cliente =
                new ClientCondition(CLIENTE_ID, "Cliente teste", false, 80);
        cliente.getShippingConditions()
                .put(new ProductCategory("bacon", 90), 10);
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-FACIL-VELHO", "3902", "CAM01R01A01A", 1, 50, 50)
                .palete("P-80", "3902", "CAM01R01A02A", 2, 50, 80);

        PickingMap map = gerarCliente(estoque,
                cliente, List.of(bacon(90, "5020")), null,
                pedido("3902", 10));

        assertEquals(List.of("P-80"), ids(map));
        assertEquals(1, map.getPlannedBoxes());
    }

    @Test
    void categoriaSemShelfLifeUsaDiasProdDaCaixaDeReferencia() throws Exception {
        // Categoria existe (percentual de 80% do mapa), mas shelfLife
        // null: a base volta a ser os Dias Prod (90) -> mínimo 72.
        PickingMap map = gerarCliente(estoqueVarejo(),
                clienteSoCategoria(80), List.of(bacon(null, "5020")), null,
                pedido("5020", 10));

        assertEquals(List.of("P-80"), ids(map));
        assertEquals(1, map.getPlannedBoxes());
    }

    @Test
    void semPercentualNaoAssumeEViaOrquestradorSegueFluxoNormal() throws Exception {
        // Cliente casado, mas sem percentual nenhum (sem geral e mapa
        // vazio): hasPercentualFor é false, a chamada direta devolve
        // mapa vazio com deficit em caixas e, via orquestrador, quem
        // coleta é o fluxo normal — aqui o perfil modo "sempre"
        // (mínimo 1/6 = 15 dias), pegando o palete velho de 20 dias.
        ClientCondition cliente =
                new ClientCondition(CLIENTE_ID, "Cliente teste", false, null);
        List<ProductCategory> categorias = List.of(bacon(90, "5020"));
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-VELHO", "5020", "CAM01R01A01A", 1, 50, 20)
                .palete("P-NOVO", "5020", "CAM01R01A02A", 2, 50, 80);

        assertFalse(ClientStrategy.hasPercentualFor(cliente, categorias, "5020"));

        PickingMap direto = gerarCliente(estoque, cliente, categorias, null,
                pedido("5020", 10));
        assertEquals(1, direto.getRequestedBoxes());
        assertEquals(0, direto.getPlannedBoxes());
        assertTrue(direto.getPallets().isEmpty());
        assertTrue(direto.getBoxes().isEmpty());
        assertFalse(direto.isOrderSatisfied());
        assertEquals(1.0, direto.getDeficit());

        CollectionProfile perfilSempre = new CollectionProfile(
                "5020-sempre", "teste", "5020",
                1, 6, 3, 6, 7, 16, 5, 10.0,
                false, true,
                CollectionProfile.ActivationMode.ALWAYS,
                List.of());
        GenerateCollectionMap orquestrador = new GenerateCollectionMap(
                new ImportPallet(estoque), new ImportStockBox(estoque),
                CONFIG, List.of(perfilSempre), Map.of(),
                List.of(cliente), categorias);
        orquestrador.toGenerate(List.of(pedido("5020", 10)));

        PickingMap map = orquestrador.getGeneratedMaps().get(0);
        assertEquals(1, map.getPlannedBoxes());
        assertEquals(List.of("P-VELHO"), ids(map));
    }

    @Test
    void deficitEmCaixasQuandoElegivelNaoCobre() throws Exception {
        // Pedido de 5 caixas (varejo: estoque de 100). Só 3 caixas
        // passam no mínimo do cliente (72 dias); as 97 do palete fácil
        // de 50 dias ficam fora. Deficit de 2, em caixas.
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-FACIL-VELHO", "5020", "CAM01R01A01A", 1, 97, 50)
                .palete("P-80", "5020", "CAM01R01A02A", 2, 3, 80);

        PickingMap map = gerarCliente(estoque,
                clienteSoCategoria(80), List.of(bacon(90, "5020")), null,
                pedido("5020", 50));

        assertEquals(5, map.getRequestedBoxes());
        assertEquals(3, map.getPlannedBoxes());
        assertEquals(List.of("P-80"), ids(map));
        assertFalse(map.isOrderSatisfied());
        assertEquals(2.0, map.getDeficit());
        assertTrue(map.getBoxes().isEmpty());
    }
}
