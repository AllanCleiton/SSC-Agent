import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.usecase.ConsolidateSalesLoad;
import com.allancleitonppma.sscagent.application.usecase.OrderPreviewConverter;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Identidade do pedido (sequência + cliente) atravessando a
 * consolidação e a conversão, base do mapa especial.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote, junto dos outros testes.</p>
 */
class OrderIdentityTest {

    private OrderPreview item(String pedido, int sequence, long customerId,
                              String condition, double kg) {
        OrderPreview preview = new OrderPreview(
                UUID.randomUUID(), "5009", kg, condition, pedido, null);
        preview.setSequence(sequence);
        preview.setCustomerId(customerId);
        preview.setIdentities(List.of(new OrderIdentity(sequence, customerId)));
        return preview;
    }

    @Test
    void condicaoNaoMesclaSequenciasDiferentes() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 6, 874544L, "DIAS = 39", 10),
                        item("2", 7, 874544L, "DIAS = 39", 10)),
                Set.of());

        assertEquals(2, resultado.size());
        assertEquals(List.of(new OrderIdentity(6, 874544L)),
                resultado.get(0).getIdentities());
        assertEquals(List.of(new OrderIdentity(7, 874544L)),
                resultado.get(1).getIdentities());
    }

    @Test
    void clienteComRegraMesclaSequenciasGuardandoIdentidades() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 6, 30895L, null, 10),
                        item("2", 7, 30895L, null, 10)),
                Set.of(30895L));

        assertEquals(1, resultado.size());
        assertEquals(30895L, resultado.get(0).getCustomerId());
        assertEquals(List.of(
                        new OrderIdentity(6, 30895L),
                        new OrderIdentity(7, 30895L)),
                resultado.get(0).getIdentities());
    }

    @Test
    void genericoPreservaIdentidadesMesmoMesclando() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 6, 111L, null, 10),
                        item("2", 7, 222L, null, 10)),
                Set.of());

        assertEquals(1, resultado.size());
        assertEquals(List.of(
                        new OrderIdentity(6, 111L),
                        new OrderIdentity(7, 222L)),
                resultado.get(0).getIdentities());
    }

    @Test
    void identidadeAtravessaConversaoComESemCondicao() {
        OrderPreviewConverter converter =
                new OrderPreviewConverter(new InterpretationEngine());

        List<InterpretedOrder> resultado = converter.converter(List.of(
                item("1", 6, 874544L, "DIAS = 39", 10),
                item("2", 7, 999L, "null", 10)));

        assertEquals(6, resultado.get(0).getSequence());
        assertEquals(874544L, resultado.get(0).getCustomerId());
        assertEquals(List.of(new OrderIdentity(6, 874544L)),
                resultado.get(0).getIdentities());
        assertEquals(7, resultado.get(1).getSequence());
        assertEquals(999L, resultado.get(1).getCustomerId());
    }
}
