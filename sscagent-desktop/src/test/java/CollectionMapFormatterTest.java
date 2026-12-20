import com.allancleitonppma.sscagent.application.services.CollectionMapFormatter;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Address;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Apresentação especial do CollectionMapFormatter: pedido com
 * condição e cliente com regra saem com cabeçalho de pedido especial
 * (sequência, cliente, condição/regra), indentação nas continuações
 * e validade por posição. Mapa comum continua igual.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, mesmo
 * lugar dos outros testes.</p>
 */
class CollectionMapFormatterTest {

    private final CollectionMapFormatter formatter = new CollectionMapFormatter();

    private InterpretedOrder pedido(String produto, String condicao,
                                    Expression expression, Long cliente,
                                    List<OrderIdentity> identidades) {
        InterpretedOrder order = new InterpretedOrder(
                produto, 100.0, condicao, "1", "null",
                expression, cliente, produto);
        order.setIdentities(identidades);
        if (identidades.size() == 1) {
            order.setSequence(identidades.get(0).sequence());
        }
        return order;
    }

    private StockBox caixa(String endereco, LocalDate validade) {
        StockBox box = new StockBox();
        box.address = new Address(endereco, null, null, null, null, 1);
        box.expirationDate = validade;
        box.packages = 0;
        box.NetWeight = 10.0;
        return box;
    }

    private Pallet palete(String id, String produto, String endereco,
                          int caixas, int dias) {
        return new Pallet(id, produto, produto, produto,
                "Fechado", new Address(endereco, null, null, null, null, 1),
                caixas, dias);
    }

    @Test
    void condicaoSaiComCabecalhoIdentidadeEValidadePorPosicao() {
        Expression expression = new Expression(null, List.of(
                new Condition(ConditionType.DIAS,
                        ComparisonOperator.GREATER_OR_EQUAL, 39)));
        PickingMap map = new PickingMap();
        map.getOrders().add(pedido("5009", "DIAS >= 39", expression, 874544L,
                List.of(new OrderIdentity(6, 874544L))));
        LocalDate validade = LocalDate.of(2027, 1, 25);
        for (int i = 0; i < 12; i++) {
            map.getBoxes().add(caixa("CAM05R14A02B", validade));
        }
        for (int i = 0; i < 26; i++) {
            map.getBoxes().add(caixa("CAM05R15A07A", validade));
        }
        map.getBoxes().add(caixa("CAM05R15A07A", validade.plusDays(1)));
        map.getBoxes().add(caixa("CAM05R15A07A", validade.plusDays(1)));

        String texto = formatter.format(List.of(map));

        assertTrue(texto.startsWith("*PEDIDO ESPECIAL"), texto);
        assertTrue(texto.contains("SEQUENCIA: 6"), texto);
        assertTrue(texto.contains("CLIENTE: 874544"), texto);
        assertTrue(texto.contains("CONDIÇÃO: DIAS >= 39"), texto);
        assertTrue(texto.contains("5009"), texto);
        assertTrue(texto.contains("40cx"), texto);
        assertTrue(texto.contains("Cam 5  Rua 14 = 2B->12cx  val. 25/01/2027"), texto);
        // mesma câmara, outra rua: continuação indentada até a rua
        assertTrue(texto.contains("Rua 15 = 7A->26cx  val. 25/01/2027"), texto);
        // mesma rua, validade diferente: linha separada
        assertTrue(texto.contains("Rua 15 = 7A->2cx  val. 26/01/2027"), texto);
        assertFalse(texto.contains("Separação do chão."), texto);
        assertFalse(texto.contains("Separação da Empilhadeira."), texto);
    }

    @Test
    void clienteComRegraListaSequenciasERegraNoCabecalho() {
        PickingMap map = new PickingMap();
        map.getOrders().add(pedido("5020", null, null, 30895L,
                List.of(new OrderIdentity(6, 30895L),
                        new OrderIdentity(7, 30895L))));
        map.setClientRuleDescription(
                "validade mínima de 80% da vida útil (bacon) (mín. 72 dias a vencer)");
        map.setRequestedBoxes(10);
        Pallet parcial = palete("P1", "5020", "CAM02R09A01B", 50, 80);
        map.getPallets().add(parcial);
        map.setPalletToRemoveBoxes(parcial);
        map.setQuantityToRemove(10);
        map.setPlannedBoxes(10);

        String texto = formatter.format(List.of(map));

        assertTrue(texto.startsWith("*PEDIDO ESPECIAL"), texto);
        assertTrue(texto.contains("SEQUENCIAS: 6, 7"), texto);
        assertTrue(texto.contains("CLIENTE: 30895"), texto);
        assertTrue(texto.contains("REGRA DO CLIENTE: validade mínima de 80%"), texto);
        assertTrue(texto.contains("Cam 2  Rua 9 = 1B->10cx  val. 80 dias a vencer"), texto);
    }

    @Test
    void mapaComumContinuaNasSecoesSemCabecalho() {
        PickingMap map = new PickingMap();
        map.getOrders().add(pedido("11076", null, null, null,
                List.of(new OrderIdentity(3, 111L),
                        new OrderIdentity(4, 222L))));
        map.setRequestedBoxes(36);
        map.getPallets().add(palete("P1", "11076", "CAM03R15A01A", 20, 300));
        map.getPallets().add(palete("P2", "11076", "CAM03R15A01B", 14, 300));
        Pallet parcial = palete("P3", "11076", "CAM03R15A01C", 50, 300);
        map.getPallets().add(parcial);
        map.setPalletToRemoveBoxes(parcial);
        map.setQuantityToRemove(2);

        String texto = formatter.format(List.of(map));

        assertTrue(texto.contains("Separação do chão."), texto);
        assertTrue(texto.contains("11076"), texto);
        assertTrue(texto.contains("36cx"), texto);
        assertTrue(texto.contains("1A 1B 1C->2cx"), texto);
        assertFalse(texto.contains("*PEDIDO ESPECIAL"), texto);
    }

    @Test
    void especiaisDeSequenciasDiferentesNaoSeApagamComoDuplicados() {
        Expression expression = new Expression(null, List.of(
                new Condition(ConditionType.DIAS,
                        ComparisonOperator.EQUAL, 39)));
        PickingMap primeiro = new PickingMap();
        primeiro.getOrders().add(pedido("5009", "DIAS = 39", expression, 874544L,
                List.of(new OrderIdentity(6, 874544L))));
        primeiro.getBoxes().add(caixa("CAM05R14A02B", LocalDate.of(2027, 1, 25)));

        PickingMap segundo = new PickingMap();
        segundo.getOrders().add(pedido("5009", "DIAS = 39", expression, 874544L,
                List.of(new OrderIdentity(7, 874544L))));
        segundo.getBoxes().add(caixa("CAM05R14A02B", LocalDate.of(2027, 1, 25)));

        String texto = formatter.format(List.of(primeiro, segundo));

        assertEquals(2, texto.split("\\*PEDIDO ESPECIAL").length - 1, texto);
        assertTrue(texto.contains("SEQUENCIA: 6"), texto);
        assertTrue(texto.contains("SEQUENCIA: 7"), texto);
    }
}
