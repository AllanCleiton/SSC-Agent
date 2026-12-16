import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.domain.model.enums.ComparisonOperator;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;
import com.allancleitonppma.sscagent.infrastructure.config.ClientConditionLoader;
import com.allancleitonppma.sscagent.infrastructure.config.CollectionProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.config.PickingConfigLoader;
import com.allancleitonppma.sscagent.infrastructure.config.ProductCategoryLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Os quatro loaders de JSON da infraestrutura: round-trip
 * save/load, exemplos embutidos (loadDefault) e erro claro em
 * JSON null / arquivo inexistente — sem fallback silencioso.
 *
 * <p>Onde entra no projeto: sscagent-desktop/src/test/java, neste
 * mesmo pacote (o desktop já tem JUnit e enxerga todos os módulos;
 * os JSONs embutidos vêm dos resources da infraestrutura).</p>
 */
class LoadersTest {

    @TempDir
    Path tempDir;

    // ---------- round-trip save/load ----------

    @Test
    void pickingConfigRoundTrip() throws Exception {
        PickingConfig original = new PickingConfig(7, 16, 100, 10.0, 1, 3, 2, 3);
        Path arquivo = tempDir.resolve("picking-config.json");

        PickingConfigLoader.save(arquivo, original);
        PickingConfig lido = PickingConfigLoader.load(arquivo);

        assertEquals(original, lido);
        assertEquals(7, lido.getMaxMovement());
        assertEquals(16, lido.getStreetChangePercent());
    }

    @Test
    void collectionProfileRoundTripComGatilhos() throws Exception {
        CollectionProfile original = new CollectionProfile(
                "11046-frango-pac", "teste", "11046",
                1, 3, 2, 3, 7, 16, 100, 10.0,
                false, true,
                CollectionProfile.ActivationMode.TRIGGER_MATCHES,
                List.of(new Condition(
                        ConditionType.PAC, ComparisonOperator.EQUAL, 8)));
        Path arquivo = tempDir.resolve("collection-profiles.json");

        CollectionProfileLoader.save(arquivo, List.of(original));
        List<CollectionProfile> lidos = CollectionProfileLoader.load(arquivo);

        assertEquals(1, lidos.size());
        CollectionProfile lido = lidos.get(0);
        assertEquals("11046-frango-pac", lido.getId());
        assertEquals("11046", lido.getProduct());
        assertEquals(CollectionProfile.ActivationMode.TRIGGER_MATCHES,
                lido.getActivationMode());
        assertEquals(1, lido.getTriggers().size());
        assertEquals(ConditionType.PAC, lido.getTriggers().get(0).getType());
        assertEquals(ComparisonOperator.EQUAL,
                lido.getTriggers().get(0).getOperator());
        assertEquals(8, ((Number) lido.getTriggers().get(0).getValue()).intValue());
    }

    @Test
    void productCategoryRoundTrip() throws Exception {
        ProductCategory frangos = new ProductCategory("Frangos", 365);
        frangos.getProductsContents().add("11046");
        Path arquivo = tempDir.resolve("product-categories.json");

        ProductCategoryLoader.save(arquivo, List.of(frangos));
        List<ProductCategory> lidas = ProductCategoryLoader.load(arquivo);

        assertEquals(1, lidas.size());
        assertEquals("Frangos", lidas.get(0).getCategoryName());
        assertEquals(365, lidas.get(0).getShelfLife());
        assertEquals(List.of("11046"), lidas.get(0).getProductsContents());
    }

    @Test
    void clientConditionRoundTripComMapaPorCategoria() throws Exception {
        ClientCondition original =
                new ClientCondition(30895L, "Cliente teste", false, 60);
        original.getShippingConditions()
                .put(new ProductCategory("Frangos", null), 70);
        Path arquivo = tempDir.resolve("client-conditions.json");

        ClientConditionLoader.save(arquivo, List.of(original));
        List<ClientCondition> lidas = ClientConditionLoader.load(arquivo);

        assertEquals(1, lidas.size());
        ClientCondition lida = lidas.get(0);
        assertEquals(30895L, lida.getCustomerId());
        assertEquals(false, lida.getConditionAll());
        assertEquals(60, lida.getShippingConditionAll());
        // O mapa volta chaveado pelo nome da categoria (equals pelo nome).
        assertEquals(70, lida.getShippingConditions()
                .get(new ProductCategory("Frangos", null)));
    }

    // ---------- exemplos embutidos ----------

    @Test
    void loadDefaultDosExemplos() throws Exception {
        PickingConfig config = PickingConfigLoader.loadDefault();
        assertEquals(7, config.getMaxMovement());
        assertEquals(100, config.getWholesaleMinBoxes());

        List<CollectionProfile> perfis = CollectionProfileLoader.loadDefault();
        assertFalse(perfis.isEmpty());
        assertTrue(perfis.stream().anyMatch(p -> "11046".equals(p.getProduct())));

        List<ProductCategory> categorias = ProductCategoryLoader.loadDefault();
        assertFalse(categorias.isEmpty());
        assertTrue(categorias.stream()
                .anyMatch(c -> c.getCategoryName().contains("Frangos")
                        && Integer.valueOf(365).equals(c.getShelfLife())));

        List<ClientCondition> clientes = ClientConditionLoader.loadDefault();
        assertFalse(clientes.isEmpty());
        assertTrue(clientes.stream()
                .anyMatch(c -> c.getCustomerId() == 30895L));
    }

    // ---------- erro claro ----------

    @Test
    void jsonNullFalhaComMensagemClaraNosQuatro() throws Exception {
        Path arquivo = tempDir.resolve("null.json");
        Files.writeString(arquivo, "null");

        IOException e1 = assertThrows(IOException.class,
                () -> PickingConfigLoader.load(arquivo));
        IOException e2 = assertThrows(IOException.class,
                () -> CollectionProfileLoader.load(arquivo));
        IOException e3 = assertThrows(IOException.class,
                () -> ProductCategoryLoader.load(arquivo));
        IOException e4 = assertThrows(IOException.class,
                () -> ClientConditionLoader.load(arquivo));

        for (IOException e : List.of(e1, e2, e3, e4)) {
            assertTrue(e.getMessage().contains("null"),
                    "mensagem deveria citar o JSON null: " + e.getMessage());
        }
    }

    @Test
    void arquivoInexistenteFalhaComMensagemClaraNosQuatro() {
        Path arquivo = tempDir.resolve("nao-existe.json");

        assertThrows(IOException.class, () -> PickingConfigLoader.load(arquivo));
        assertThrows(IOException.class, () -> CollectionProfileLoader.load(arquivo));
        assertThrows(IOException.class, () -> ProductCategoryLoader.load(arquivo));
        assertThrows(IOException.class, () -> ClientConditionLoader.load(arquivo));
    }
}
