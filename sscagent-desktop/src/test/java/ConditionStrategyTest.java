import com.allancleitonppma.sscagent.application.config.PickingConfig;
import com.allancleitonppma.sscagent.application.pickingStrategies.CollectionProfile;
import com.allancleitonppma.sscagent.application.pickingStrategies.ConditionStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.StandardStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.WholesaleStrategy;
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
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConditionStrategyTest {

    @Test
    void shouldProcessConditionStrategy() throws Exception {



        // preparar Order + Infrastructure
        OrderPreview order = new OrderPreview(
                UUID.randomUUID(),
                "11046",
                1000,
                "pac = 8",
                "123456",
                null
        );

        ImportStockBox importStockBox = new ImportStockBox(new ExcelLoaderStockBox(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\StockBox.xls")));
        ImportPallet importPallet = new ImportPallet(new ExcelLoaderPallet(Path.of("C:\\Users\\allan\\Documents\\MyWorkspace\\SSCAgent\\SSCAGENT\\sscagent-desktop\\src\\main\\resources\\Data\\Pallet.xls")));
        //Instanciando um InterpretationEngine, para a posteriore interpretar a order
        InterpretationEngine engine =  new InterpretationEngine();

        // A partir da order, o interpretationEngine cria uma InterpretedOrder, que e uma ordem com sua condition interpretada
        InterpretedOrder result =  engine.interpret(order);

        List<InterpretedOrder> orders = new ArrayList<>();
        orders.add(result);

        PickingConfig config = PickingConfig.loadDefault();


        List<CollectionProfile> collectionProfiles = CollectionProfile.loadDefault();

        GenerateCollectionMap collectionMap = new GenerateCollectionMap(
                importPallet,
                importStockBox,
                config,
                collectionProfiles,
                null
        );

        collectionMap.toGenerate(orders);

        List<PickingMap> maps = collectionMap.getGeneratedMaps();

        for(PickingMap map : maps){
            System.out.println("Mapa: " + map.getId()+"\n");
            System.out.println("Ordem de carga: \n" + result + "\n");

            for(Pallet pallet: map.getPallets()){
                System.out.println(pallet);
                System.out.println();
            }

            for(StockBox box: map.getBoxes()){
                System.out.println(box);
                System.out.println();
            }
        }


        assertTrue(true);
    }
}