import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.infrastructure.config.ClientConditionLoader;
import com.allancleitonppma.sscagent.infrastructure.config.ProductCategoryLoader;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class ClientConditionTest {

    @Test
    void shouldProcessConditionStrategy() throws Exception {
        List<ClientCondition> clientConditions = ClientConditionLoader.loadDefault();
        List<ProductCategory> categorias = ProductCategoryLoader.loadDefault();

        Map<String, ProductCategory> categoriaPorNome = categorias.stream()
                .collect(Collectors.toMap(ProductCategory::getCategoryName, c -> c));

        clientConditions.forEach(condition -> {
            System.out.println(condition.getCustomerId() + " - " + condition.getSocialReason()
                    + " | geral=" + condition.getShippingConditionAll() + "%"
                    + " | conditionAll=" + condition.getConditionAll());

            condition.getShippingConditions().forEach((categoria, percentual) -> {
                ProductCategory completa = categoriaPorNome.get(categoria.getCategoryName());
                if (completa == null) {
                    System.out.println("  " + categoria.getCategoryName() + " -> " + percentual
                            + "% | categoria não cadastrada");
                } else {
                    System.out.println("  " + completa.getCategoryName() + " -> " + percentual
                            + "% | shelfLife=" + completa.getShelfLife()
                            + " | produtos=" + completa.getProductsContents());
                }
            });
        });
    }

}
