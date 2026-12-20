package com.allancleitonppma.sscagent.infrastructure.config;

import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persiste o último palete visitado por produto.
 *
 * <p>Formato do arquivo JSON: código Sankhya do produto -&gt; etiqueta
 * do palete. A chave é o Sankhya porque é assim que o
 * {@code GenerateCollectionMap} procura em
 * {@code lastVisitedPalletByProduct.get(order.getProduct())}.</p>
 *
 * <p>Mapa de coleta por condição não marca último palete: pedido com
 * expressão é ignorado na atualização. Só entra o palete parcial que
 * ainda sobrou com caixas depois da coleta.</p>
 */
public class LastVisitedPalletStore {

    /**
     * Caminho padrão do arquivo de estado: pasta {@code Data}, relativa
     * à pasta de onde o sistema é executado. Não fica em resources
     * porque resources é para arquivo que o sistema só lê; este arquivo
     * muda a cada geração e precisa ser gravável também com o sistema
     * empacotado. Caminho relativo, sem nome de usuário, para funcionar
     * em qualquer PC.
     */
    private static final Path DEFAULT_FILE = Path.of(
            "Data", "last-visited-pallets.json");


    private final Path file;
    private final ObjectMapper mapper = new ObjectMapper();

    /** Usa o caminho padrão da pasta Data. */
    public LastVisitedPalletStore() {
        this(DEFAULT_FILE);
    }

    /** Caminho próprio, para teste. */
    public LastVisitedPalletStore(Path file) {
        this.file = file;
    }

    /** Arquivo ausente = nenhum último palete conhecido. */
    public Map<String, String> load() throws IOException {
        if (file == null || !Files.exists(file) || Files.size(file) == 0) {
            return new LinkedHashMap<>();
        }
        Map<String, String> loaded = mapper.readValue(
                file.toFile(), new TypeReference<Map<String, String>>() {});
        return loaded == null ? new LinkedHashMap<>() : new LinkedHashMap<>(loaded);
    }

    public void save(Map<String, String> lastVisitedByProduct) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temp = parent.resolve(file.getFileName() + ".tmp");
        mapper.writerWithDefaultPrettyPrinter()
                .writeValue(temp.toFile(), lastVisitedByProduct);
        Files.move(temp, file,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE);
    }

    /** Zeramento consciente: fechamento normal do sistema. */
    public void clear() throws IOException {
        if (file != null) {
            Files.deleteIfExists(file);
        }
    }

    /**
     * Atualiza o mapa a partir dos mapas gerados e grava o arquivo.
     * Produto coletado sem parcial com saldo sai do mapa; produto não
     * gerado nesta rodada mantém o registro anterior.
     */
    public Map<String, String> updateAndSave(List<PickingMap> pickingMaps)
            throws IOException {
        Map<String, String> updated = load();
        if (pickingMaps != null) {
            for (PickingMap pickingMap : pickingMaps) {
                update(updated, pickingMap);
            }
        }
        save(updated);
        return updated;
    }

    private void update(Map<String, String> updated, PickingMap pickingMap) {
        if (pickingMap == null || pickingMap.getOrders() == null
                || pickingMap.getOrders().isEmpty()) {
            return;
        }
        InterpretedOrder order = pickingMap.getOrders().get(0);
        if (order == null || order.getProduct() == null
                || order.getExpression() != null) {
            // Coleta por condição não marca último palete visitado.
            return;
        }

        Pallet partial = pickingMap.getPalletToRemoveBoxes();
        Integer quantityToRemove = pickingMap.getQuantityToRemove();
        if (partial == null || partial.getPalletID() == null
                || quantityToRemove == null
                || partial.getExpectedBoxCount() - quantityToRemove <= 0) {
            updated.remove(order.getProduct());
            return;
        }
        updated.put(order.getProduct(), partial.getPalletID());
    }
}
