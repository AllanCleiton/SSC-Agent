
import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.usecase.ConsolidateSalesLoad;
import com.allancleitonppma.sscagent.application.usecase.OrderPreviewConverter;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Agrupamento máximo da tela de análise (desenho do Allan,
 * 20/12/2026): condição igual junta sequências e clientes
 * diferentes, inclusive cliente com regra que ganhou condição;
 * instrução sem condição agrupa pelo texto para avaliação,
 * independentemente de pedido, sequência ou cliente; cliente com
 * regra sem condição e sem instrução separa; o resto agrupa. As
 * identidades guardam as origens para a coluna Sequência(s) e
 * para o cabeçalho do bloco especial.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote, junto dos outros testes.</p>
 */
class OrderIdentityTest {

    private OrderPreview item(String pedido, int sequence, long customerId,
                              String condition, String instruction, double kg) {
        OrderPreview preview = new OrderPreview(
                UUID.randomUUID(), "11046", kg, condition, pedido, instruction);
        preview.setEtiquetteCode("11046");
        preview.setSequence(sequence);
        preview.setCustomerId(customerId);
        preview.setIdentities(List.of(new OrderIdentity(sequence, customerId)));
        return preview;
    }

    @Test
    void condicaoIgualJuntaSequenciasEClientes() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 4, 111L, "PAC = 7", null, 20),
                        item("2", 5, 222L, "PAC = 7", null, 20),
                        item("3", 6, 333L, "PAC = 7", null, 20)),
                Map.of());

        assertEquals(1, resultado.size());
        assertEquals(60, resultado.get(0).getNeed());
        assertEquals(List.of(
                        new OrderIdentity(4, 111L),
                        new OrderIdentity(5, 222L),
                        new OrderIdentity(6, 333L)),
                resultado.get(0).getIdentities());
        assertNull(resultado.get(0).getSequence());
        assertNull(resultado.get(0).getCustomerId());
    }

    @Test
    void clienteComRegraComCondicaoJuntaPelaCondicao() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 4, 30895L, "PAC = 7", "frango c/ 7", 20),
                        item("2", 5, 222L, "PAC = 7", null, 20)),
                Map.of(30895L, "CLIENTE COM REGRA"));

        assertEquals(1, resultado.size());
        assertEquals(40, resultado.get(0).getNeed());
        assertEquals(2, resultado.get(0).getIdentities().size());
    }

    @Test
    void instrucaoIgualAgrupaIndependentementeDePedidoSequenciaECliente() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 4, 111L, null, "frango c/ 7", 20),
                        item("2", 5, 222L, null, "frango c/ 7", 20),
                        item("3", 6, 30895L, null, "frango c/ 7", 20),
                        item("4", 7, 333L, null, "frango c/ 8", 20)),
                Map.of(30895L, "CLIENTE COM REGRA"));

        // Mesmo texto junta os três primeiros, inclusive o cliente
        // com regra; texto diferente fica em outra linha.
        assertEquals(2, resultado.size());
        assertEquals(60, resultado.get(0).getNeed());
        assertEquals(List.of(
                        new OrderIdentity(4, 111L),
                        new OrderIdentity(5, 222L),
                        new OrderIdentity(6, 30895L)),
                resultado.get(0).getIdentities());
        assertNull(resultado.get(0).getSequence());
        assertNull(resultado.get(0).getCustomerId());
        assertEquals(7, resultado.get(1).getSequence());
    }

    @Test
    void clienteComRegraSemCondicaoSeparaDoGenerico() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 4, 30895L, null, null, 20),
                        item("2", 5, 30895L, null, null, 20),
                        item("3", 6, 222L, null, null, 20),
                        item("4", 7, 333L, null, null, 20)),
                Map.of(30895L, "CLIENTE COM REGRA"));

        // Mesmo cliente com regra junta as sequências dele; os
        // genéricos juntam entre si.
        assertEquals(2, resultado.size());
        assertEquals(30895L, resultado.get(0).getCustomerId());
        assertEquals(40, resultado.get(0).getNeed());
        assertEquals(2, resultado.get(0).getIdentities().size());
        assertNull(resultado.get(1).getCustomerId());
        assertEquals(40, resultado.get(1).getNeed());
        assertEquals(2, resultado.get(1).getIdentities().size());
    }

    @Test
    void condicaoDiferenteNaoJunta() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 4, 111L, "PAC = 7", null, 20),
                        item("2", 5, 222L, "PAC = 8", null, 20),
                        item("3", 6, 333L, null, null, 20)),
                Map.of());

        assertEquals(3, resultado.size());
    }

    @Test
    void identidadeAtravessaConversaoComESemCondicao() {
        OrderPreviewConverter converter =
                new OrderPreviewConverter(new InterpretationEngine());

        List<InterpretedOrder> resultado = converter.converter(List.of(
                item("1", 6, 874544L, "DIAS = 39", null, 10),
                item("2", 7, 999L, "null", null, 10)));

        assertEquals(6, resultado.get(0).getSequence());
        assertEquals(874544L, resultado.get(0).getCustomerId());
        assertEquals(List.of(new OrderIdentity(6, 874544L)),
                resultado.get(0).getIdentities());
        assertEquals(7, resultado.get(1).getSequence());
        assertEquals(999L, resultado.get(1).getCustomerId());
    }
}
