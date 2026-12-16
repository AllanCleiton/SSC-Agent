
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regra do percentual do cliente (coração da futura ClientStrategy):
 * qual percentual vale para cada categoria, sem coleta envolvida.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote (o desktop já tem JUnit e enxerga todos os módulos).
 * Substitui o ClientConditionTest manual que só imprimia.</p>
 */
class ClientConditionTest {

    private static final ProductCategory FRANGOS =
            new ProductCategory("Frangos", 365);
    private static final ProductCategory BACON =
            new ProductCategory("bacon", 90);

    private ClientCondition cliente(Boolean conditionAll, Integer geral) {
        ClientCondition condition = new ClientCondition(
                30895L, "Cliente de teste", conditionAll, geral);
        condition.getShippingConditions().put(FRANGOS, 70);
        condition.getShippingConditions().put(BACON, 80);
        return condition;
    }

    @Test
    void conditionAllLigadoIgnoraMapaECaiNoGeral() {
        ClientCondition condition = cliente(true, 60);

        assertEquals(Optional.of(60), condition.percentualPara(FRANGOS));
        assertEquals(Optional.of(60), condition.percentualPara(BACON));
    }

    @Test
    void conditionAllDesligadoUsaPercentualDaCategoria() {
        ClientCondition condition = cliente(false, 60);

        assertEquals(Optional.of(70), condition.percentualPara(FRANGOS));
        assertEquals(Optional.of(80), condition.percentualPara(BACON));
    }

    @Test
    void categoriaAusenteDoMapaCaiNoGeral() {
        ClientCondition condition = cliente(false, 60);
        ProductCategory semEntrada = new ProductCategory("Cortes suínos", 90);

        assertEquals(Optional.of(60), condition.percentualPara(semEntrada));
    }

    @Test
    void categoriaNullCaiNoGeral() {
        assertEquals(Optional.of(60), cliente(false, 60).percentualPara(null));
        assertEquals(Optional.of(60), cliente(true, 60).percentualPara(null));
    }

    @Test
    void semPercentualAplicavelRetornaVazio() {
        // Sem geral e categoria fora do mapa: nada cadastrado para o caso.
        ClientCondition semGeral = cliente(false, null);
        ProductCategory semEntrada = new ProductCategory("Cortes suínos", 90);
        assertTrue(semGeral.percentualPara(semEntrada).isEmpty());
        assertTrue(semGeral.percentualPara(null).isEmpty());

        // conditionAll ligado sem geral: o mapa é ignorado e não sobra nada.
        assertTrue(cliente(true, null).percentualPara(FRANGOS).isEmpty());
    }

    @Test
    void percentualForaDeZeroACemEhRejeitado() {
        assertThrows(IllegalArgumentException.class,
                () -> new ClientCondition(1L, "X", false, 101));
        assertThrows(IllegalArgumentException.class,
                () -> new ClientCondition(1L, "X", false, -1));

        ClientCondition condition = cliente(false, 60);
        assertThrows(IllegalArgumentException.class,
                () -> condition.setShippingConditionAll(150));
    }

    @Test
    void equalsEHashCodePeloCustomerId() {
        ClientCondition um = new ClientCondition(30895L, "Nome um", false, 60);
        ClientCondition mesmoCliente =
                new ClientCondition(30895L, "Nome dois", true, 90);
        ClientCondition outroCliente =
                new ClientCondition(30880L, "Nome um", false, 60);

        assertEquals(um, mesmoCliente);
        assertEquals(um.hashCode(), mesmoCliente.hashCode());
        assertNotEquals(um, outroCliente);

        Set<ClientCondition> conjunto = new HashSet<>();
        conjunto.add(um);
        conjunto.add(mesmoCliente);
        conjunto.add(outroCliente);
        assertEquals(2, conjunto.size());
    }
}
