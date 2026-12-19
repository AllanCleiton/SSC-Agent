import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.usecase.OrderPreviewConverter;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Testes do OrderPreviewConverter.
 *
 * <p>Cada teste segue o mesmo roteiro: monta a entrada, chama o
 * conversor e AFIRMA o resultado com assertEquals/assertNull/
 * assertNotNull. Se alguma afirmação falhar, o teste quebra e
 * mostra o esperado x o obtido — é isso que transforma o teste
 * em rede de segurança, em vez de só imprimir no console.</p>
 */
public class OrderPreviewConverterTest {

    private final OrderPreviewConverter converter =
            new OrderPreviewConverter(new InterpretationEngine());

    @Test
    public void itemSemCondicaoSaiComExpressaoNula() {
        OrderPreview semCondicao = new OrderPreview(
                UUID.randomUUID(),
                "11046",
                400.00,
                "null",
                "89475",
                ""
        );

        List<InterpretedOrder> processados =
                converter.converter(List.of(semCondicao));

        // Entrou 1 pedido, tem que sair 1 pedido.
        assertEquals(1, processados.size());

        InterpretedOrder resultado = processados.get(0);

        // Os dados atravessam iguais...
        assertEquals("11046", resultado.getProduct());
        assertEquals(400.00, resultado.getNeed());
        assertEquals("89475", resultado.getOrder());

        // ...e sem condição, a expressão é nula (sem exceção).
        assertNull(resultado.getExpression());
        assertNull(resultado.getCustomerId());
    }

    @Test
    public void itemComPacIgualA8SaiComCondicaoInterpretada() {
        OrderPreview comPac = new OrderPreview(
                UUID.randomUUID(),
                "11046",
                160.00,
                "PAC = 8",
                "154874",
                "Preciso de frango c/8"
        );

        List<InterpretedOrder> processados =
                converter.converter(List.of(comPac));

        assertEquals(1, processados.size());

        InterpretedOrder resultado = processados.get(0);

        // Com condição, a expressão vem preenchida...
        assertNotNull(resultado.getExpression());

        // ...com uma única condição: PAC, igual, valor 8.
        List<Condition> condicoes =
                resultado.getExpression().getConditions();
        assertEquals(1, condicoes.size());
        assertEquals(ConditionType.PAC, condicoes.get(0).getType());
        assertEquals(ComparisonOperator.EQUAL,
                condicoes.get(0).getOperator());
        assertEquals(8, condicoes.get(0).getValue());
    }

    @Test
    public void itemDeClienteMantemOCustomerId() {
        OrderPreview deCliente = new OrderPreview(
                UUID.randomUUID(),
                "11046",
                400.00,
                "null",
                "89475",
                ""
        );
        deCliente.setCustomerId(245654L);

        List<InterpretedOrder> processados =
                converter.converter(List.of(deCliente));

        assertEquals(1, processados.size());

        // O cliente atravessa a conversão: é ele que faz a
        // ClientStrategy reconhecer o pedido depois.
        assertEquals(245654L, processados.get(0).getCustomerId());
        assertNull(processados.get(0).getExpression());
    }
}
