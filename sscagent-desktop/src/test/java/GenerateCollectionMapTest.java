
import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import com.allancleitonppma.sscagent.application.usecase.GenerateCollectionMap;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.domain.model.enums.LogicalOperator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Roteamento do orquestrador: cada pedido caindo na estratégia certa
 * da ordem combinada (condição -> perfil/Condition; sem condição ->
 * cliente -> perfil sempre -> atacado/varejo).
 *
 * <p>Sem planilha: importadores fake em memória, com estoque montado
 * para o resultado denunciar qual estratégia coletou (paletes x
 * caixas, tamanho filtrado, validade mínima aplicada).</p>
 *
 * <p>Um orquestrador novo por cenário, porque o generatedMaps
 * acumula entre chamadas do mesmo orquestrador.</p>
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote (o desktop já tem JUnit e enxerga todos os módulos).</p>
 */
class GenerateCollectionMapTest {

    private static final PickingConfig CONFIG =
            new PickingConfig(7, 16, 100, 10.0, 1, 3, 2, 3);

    // ---------- estoque fake ----------

    private static class EstoqueFake implements PalletReader, StockBoxReader {
        final List<Pallet> pallets = new ArrayList<>();
        final List<StockBox> boxes = new ArrayList<>();

        EstoqueFake palete(String id, String produto, String endereco,
                           int peso, int caixas, int dias,
                           int pacotes, double pesoCaixa, int diasProducao) {
            Address address = new Address(endereco, null, null, null, null, peso);
            pallets.add(new Pallet(id, produto, produto, produto,
                    "Fechado", address, caixas, dias));
            for (int i = 0; i < caixas; i++) {
                StockBox box = new StockBox();
                box.address = address;
                box.palletId = id;
                box.productCode = produto;
                // ConditionStrategy compara SankhyaId.equals(...):
                // sem preencher, NPE. No estoque real ele vem do
                // IdIntegration; aqui o código do produto serve.
                box.SankhyaId = Long.valueOf(produto);
                box.packages = pacotes;
                box.NetWeight = pesoCaixa;
                box.daysToExpiry = dias;
                box.productionDate = LocalDate.of(2026, 1, 1);
                box.expirationDate = box.productionDate.plusDays(diasProducao);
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

    private PickingMap gerar(EstoqueFake estoque,
                             List<CollectionProfile> perfis,
                             List<ClientCondition> clientes,
                             InterpretedOrder pedido) throws IOException {
        GenerateCollectionMap orquestrador = new GenerateCollectionMap(
                new ImportPallet(estoque), new ImportStockBox(estoque),
                CONFIG, perfis, Map.of(), clientes, List.of());
        orquestrador.toGenerate(List.of(pedido));
        assertEquals(1, orquestrador.getGeneratedMaps().size());
        return orquestrador.getGeneratedMaps().get(0);
    }

    private CollectionProfile perfilFrangoGatilho() {
        return new CollectionProfile(
                "11046-frango-pac", "teste", "11046",
                1, 3, 2, 3, 7, 16, 100, 10.0,
                false, true,
                CollectionProfile.ActivationMode.TRIGGER_MATCHES,
                List.of(new Condition(
                        ConditionType.PAC, ComparisonOperator.EQUAL, 8)));
    }

    private CollectionProfile perfil5020Sempre() {
        // Validade mínima de varejo 1/6 (15 dias em 90), mais folgada
        // que a global 1/3 (30 dias): denuncia quando o perfil coleta.
        return new CollectionProfile(
                "5020-sempre", "teste", "5020",
                1, 6, 3, 6, 7, 16, 5, 10.0,
                false, true,
                CollectionProfile.ActivationMode.ALWAYS,
                List.of());
    }

    private EstoqueFake estoqueFrango() {
        // C/9 fácil na frente, C/8 logo atrás: quem filtra PAC=8
        // ignora o C/9 mesmo ele sendo mais fácil.
        return new EstoqueFake()
                .palete("P-C9", "11046", "CAM03R11A01A", 1, 50, 300, 9, 20.0, 365)
                .palete("P-C8", "11046", "CAM03R11A02A", 2, 50, 300, 8, 20.0, 365);
    }

    private EstoqueFake estoque5020() {
        // Palete velho (20 dias) fácil, palete novo (80 dias) atrás.
        return new EstoqueFake()
                .palete("P-VELHO", "5020", "CAM01R01A01A", 1, 50, 20, 0, 10.0, 90)
                .palete("P-NOVO", "5020", "CAM01R01A02A", 2, 50, 80, 0, 10.0, 90);
    }

    private Expression pac8() {
        return new Expression(LogicalOperator.AND, List.of(new Condition(
                ConditionType.PAC, ComparisonOperator.EQUAL, 8)));
    }

    // ---------- cenários ----------

    @Test
    void condicaoComGatilhoEmAtacadoVaiParaPerfil() throws Exception {
        // 1.000 kg = 50 caixas: atacado pela regra do perfil
        // (>= 10% do estoque de 100). Perfil coleta por palete,
        // só C/8: mapa com paletes, sem caixas individuais.
        PickingMap map = gerar(estoqueFrango(),
                List.of(perfilFrangoGatilho()), List.of(),
                new InterpretedOrder("11046", 1000, "pac = 8", "1", null, pac8(), "11046"));

        assertEquals(50, map.getRequestedBoxes());
        assertEquals(50, map.getPlannedBoxes());
        assertEquals(List.of("P-C8"),
                map.getPallets().stream().map(Pallet::getPalletID).toList());
        assertTrue(map.getBoxes().isEmpty());
    }

    @Test
    void condicaoComGatilhoEmVarejoVaiParaCondition() throws Exception {
        // 20 kg = 1 caixa: varejo, gatilho não assume e quem coleta
        // é a Condition — por caixas individuais, sem preencher o
        // contrato de caixas pedidas/planejadas.
        PickingMap map = gerar(estoqueFrango(),
                List.of(perfilFrangoGatilho()), List.of(),
                new InterpretedOrder("11046", 20, "pac = 8", "1", null, pac8(), "11046"));

        assertEquals(1, map.getBoxes().size());
        assertEquals(8, map.getBoxes().get(0).packages);
        assertTrue(map.getPallets().isEmpty());
        assertNull(map.getRequestedBoxes());
    }

    @Test
    void semCondicaoComClienteCasadoVaiParaClientStrategy() throws Exception {
        // Cliente casado pelo customerId e com percentual: a
        // ClientStrategy assume antes do perfil "sempre". Sem
        // categoria cadastrada para o 5020, cai no percentual
        // geral de 60% sobre os 90 dias de produção = mínimo de
        // 54 dias — o palete velho fácil de 20 dias, que o perfil
        // pegaria (mínimo 1/6), fica barrado e quem entra é o
        // P-NOVO de 80 dias.
        ClientCondition cliente =
                new ClientCondition(30895L, "Cliente teste", false, 60);
        cliente.getShippingConditions()
                .put(new ProductCategory("bacon", 90), 80);

        PickingMap map = gerar(estoque5020(),
                List.of(perfil5020Sempre()), List.of(cliente),
                new InterpretedOrder("5020", 10, null, "1", null, null, 30895L));

        assertEquals(1, map.getPlannedBoxes());
        assertEquals("P-NOVO", map.getPallets().get(0).getPalletID());
    }

    @Test
    void semCondicaoComPerfilSempreVaiParaPerfil() throws Exception {
        // Sem cliente e sem condição: perfil "sempre" assume o
        // produto e aplica a validade mínima dele (1/6 = 15 dias),
        // pegando o palete velho fácil que a regra global barraria.
        PickingMap map = gerar(estoque5020(),
                List.of(perfil5020Sempre()), List.of(),
                new InterpretedOrder("5020", 10, null, "1", null, null, "5020"));

        assertEquals(1, map.getPlannedBoxes());
        assertEquals("P-VELHO", map.getPallets().get(0).getPalletID());
    }

    @Test
    void semNadaEspecificoCaiEmAtacadoOuVarejoDaConfig() throws Exception {
        // Produto sem perfil e sem cliente. Palete novo fácil na
        // rua 1, palete velho no fundo da rua 2.
        EstoqueFake estoque = new EstoqueFake()
                .palete("P-NOVO", "3902", "CAM01R01A01A", 1, 30, 80, 0, 10.0, 90)
                .palete("P-VELHO", "3902", "CAM01R02A07C", 20, 50, 61, 0, 10.0, 90);

        // Varejo (1 caixa): facilidade vence, pega o novo fácil.
        PickingMap varejo = gerar(estoque, List.of(), List.of(),
                new InterpretedOrder("3902", 10, null, "1", null, null, "3902"));
        assertEquals(1, varejo.getPlannedBoxes());
        assertEquals("P-NOVO", varejo.getPallets().get(0).getPalletID());

        // Atacado (60 caixas): a rua base não cobre sozinha e o
        // palete velho da outra rua entra no plano — no varejo ele
        // nunca seria o primeiro, pela dificuldade de acesso.
        PickingMap atacado = gerar(estoque, List.of(), List.of(),
                new InterpretedOrder("3902", 600, null, "2", null, null,"3902"));
        assertEquals(60, atacado.getPlannedBoxes());
        assertTrue(atacado.getPallets().stream()
                .anyMatch(p -> p.getPalletID().equals("P-VELHO")));
    }
}
