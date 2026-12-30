

import com.allancleitonppma.sscagent.application.usecase.ConsolidateSalesLoad;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Consolidação separando cliente com regra (base da ClientStrategy).
 *
 * <p>Os cenários usam a entrada por lista de previews
 * ({@code salesLoadUseCase == null}), sem ler arquivo: o que está sob
 * teste é o agrupamento, não a importação.</p>
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote (o desktop já tem JUnit e enxerga todos os módulos).</p>
 */
class ConsolidateSalesLoadTest {

    private static final long CLIENTE_COM_REGRA = 30895L;
    private static final long CLIENTE_SEM_REGRA = 99999L;

    private OrderPreview item(String pedido, double kg, Long customerId) {
        OrderPreview preview = new OrderPreview(
                UUID.randomUUID(), "5020", kg, null, pedido, null);
        preview.setCustomerId(customerId);
        return preview;
    }

    private OrderPreview porCliente(List<OrderPreview> resultado, Long customerId) {
        return resultado.stream()
                .filter(p -> customerId == null
                        ? p.getCustomerId() == null
                        : customerId.equals(p.getCustomerId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "sem grupo para customerId=" + customerId));
    }

    @Test
    void clienteComRegraSaiDoGenerico() throws Exception {
        // Exemplo do Allan: 90 kg no total, 10 kg de cliente com regra
        // -> 80 kg genérico + 10 kg daquele cliente.
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 50, CLIENTE_SEM_REGRA),
                        item("2", 30, null),
                        item("3", 10, CLIENTE_COM_REGRA)),
                Map.of(CLIENTE_COM_REGRA, "CLIENTE COM REGRA"));

        assertEquals(2, resultado.size());
        assertEquals(80.0, porCliente(resultado, null).getNeed());
        assertEquals(10.0, porCliente(resultado, CLIENTE_COM_REGRA).getNeed());
    }

    @Test
    void mesmoClienteComRegraMesclaEntreSi() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 6, CLIENTE_COM_REGRA),
                        item("2", 4, CLIENTE_COM_REGRA),
                        item("3", 80, null)),
                Map.of(CLIENTE_COM_REGRA, "CLIENTE COM REGRA"));

        assertEquals(2, resultado.size());
        OrderPreview doCliente = porCliente(resultado, CLIENTE_COM_REGRA);
        assertEquals(10.0, doCliente.getNeed());
        assertEquals(List.of("1", "2"), doCliente.getConsolidateOrders());
    }

    @Test
    void clienteSemRegraMesclaNoGenericoComCustomerIdNull() throws Exception {
        List<OrderPreview> resultado = ConsolidateSalesLoad.consolidate(
                null, null,
                List.of(
                        item("1", 40, CLIENTE_SEM_REGRA),
                        item("2", 40, 88888L)),
                Map.of(CLIENTE_COM_REGRA, "CLIENTE COM REGRA"));

        assertEquals(1, resultado.size());
        assertEquals(80.0, resultado.get(0).getNeed());
        assertNull(resultado.get(0).getCustomerId());
    }

    @Test
    void conjuntoVazioMantemComportamentoAntigo() throws Exception {
        List<OrderPreview> itens = List.of(
                item("1", 10, CLIENTE_COM_REGRA),
                item("2", 80, null));

        // Sobrecarga antiga, sem conjunto: todo mundo mescla.
        List<OrderPreview> antigo =
                ConsolidateSalesLoad.consolidate(null, null, itens);
        assertEquals(1, antigo.size());
        assertEquals(90.0, antigo.get(0).getNeed());
        assertNull(antigo.get(0).getCustomerId());

        // Conjunto vazio ou null na sobrecarga nova: idem.
        assertEquals(1, ConsolidateSalesLoad.consolidate(
                null, null, itens, Map.of()).size());
        assertEquals(1, ConsolidateSalesLoad.consolidate(
                null, null, itens, null).size());
    }
}
