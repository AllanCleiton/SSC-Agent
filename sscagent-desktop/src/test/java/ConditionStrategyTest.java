
import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.application.usecase.GenerateCollectionMap;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderPallet;
import com.allancleitonppma.sscagent.infrastructure.adapters.excel.ExcelLoaderStockBox;
import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.infrastructure.config.CollectionProfileLoader;
import com.allancleitonppma.sscagent.infrastructure.config.PickingConfigLoader;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConditionStrategyTest {

    @Test
    void shouldProcessConditionStrategy() throws Exception {

        // 10.000kg de frango = 500 caixas: quantidade de atacado,
        // então quem assume é o perfil do 11046, não a Condition
        OrderPreview order = new OrderPreview(
                UUID.randomUUID(),
                "11046",
                10000,
                "pac = 8",
                "123456",
                null
        );

        ImportStockBox importStockBox = new ImportStockBox(new ExcelLoaderStockBox(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\StockBox.xls")));
        ImportPallet importPallet = new ImportPallet(new ExcelLoaderPallet(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\Pallet.xls")));

        InterpretationEngine engine = new InterpretationEngine();
        InterpretedOrder result = engine.interpret(order);

        List<InterpretedOrder> orders = new ArrayList<>();
        orders.add(result);

        PickingConfig config = PickingConfigLoader.loadDefault();
        List<CollectionProfile> collectionProfiles = CollectionProfileLoader.loadDefault();

        GenerateCollectionMap collectionMap = new GenerateCollectionMap(importPallet, importStockBox, config, collectionProfiles, null);
        collectionMap.toGenerate(orders);

        List<PickingMap> maps = collectionMap.getGeneratedMaps();

        // um pedido, um mapa
        assertEquals(1, maps.size());

        PickingMap map = maps.get(0);
        assertNotNull(map);

        // 10.000kg / 20kg por caixa = 500 caixas pedidas
        assertEquals(500, map.getRequestedBoxes());

        // coletou alguma coisa
        assertTrue(map.getPlannedBoxes() > 0);

        System.out.println("Mapa: " + map.getId());
        System.out.println("Pedidas: " + map.getRequestedBoxes()
                + " | Planejadas: " + map.getPlannedBoxes()
                + " | Atendido: " + map.orderSatisfied()
                + " | Deficit: " + map.getDeficit());

        for (Pallet pallet : map.getPallets()) {
            System.out.println(pallet);
            System.out.println();
        }
    }
}