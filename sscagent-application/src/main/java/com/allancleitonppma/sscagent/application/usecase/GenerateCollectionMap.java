package com.allancleitonppma.sscagent.application.usecase;



import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.pickingStrategies.ConditionStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.PickingStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.StandardStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.UserProfileStrategy;
import com.allancleitonppma.sscagent.application.pickingStrategies.WholesaleStrategy;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Orquestrador: recebe a lista de pedidos consolidados, escolhe a
 * estratégia de cada pedido e gera um PickingMap por pedido.
 *
 * <p>Fluxo (ordem confirmada pelo Allan em 13/12/2026):</p>
 * <ol>
 *   <li>pedido tem condição de envio (expressão)? primeiro pergunta se
 *       algum perfil de coleta casa com o pedido
 *       ({@link UserProfileStrategy#matchingProfile}); casou (gatilho +
 *       quantidade de atacado pela regra do perfil, ou perfil modo
 *       "sempre") -&gt; UserProfileStrategy; não casou -&gt;
 *       ConditionStrategy, sem alteração nela — a decisão é do
 *       orquestrador, não dela;</li>
 *   <li>sem condição: cliente tem condição cadastrada
 *       ({@link #matchingClientCondition}, casamento pelo
 *       {@code customerId} do pedido)? -&gt; ClientStrategy
 *       (futura, gancho {@link #resolveClientStrategy});</li>
 *   <li>produto tem perfil modo "sempre"? -&gt; UserProfileStrategy;</li>
 *   <li>nenhum dos anteriores -&gt; atacado ou varejo pela
 *       {@link PickingConfig} global
 *       ({@code config.isWholesale(caixas, estoque)}):
 *       atacado -&gt; WholesaleStrategy (sem último palete);
 *       varejo -&gt; StandardStrategy (com o último palete do produto).</li>
 * </ol>
 *
 * <p>Estado temporário da ClientStrategy (base entregue antes da
 * coleta dela): o casamento do cliente já está pronto
 * ({@link #matchingClientCondition}), mas a lógica de coleta da
 * ClientStrategy ainda não foi definida. Por isso
 * {@link #resolveClientStrategy} retorna {@code null} por enquanto —
 * mesmo quando o cliente tem condição — e o fluxo segue para o perfil
 * modo "sempre" e, depois, atacado/varejo, em vez de devolver uma
 * estratégia que gere mapa nulo. Quando a coleta for implementada, só
 * esse método muda: ele passa a devolver a ClientStrategy do cliente
 * casado, usando as categorias de produto, sem tocar na ordem acima
 * (condição do pedido primeiro; sem condição -&gt; cliente -&gt; perfil
 * sempre -&gt; atacado/varejo).</p>
 *
 * <p>Sem perfis (lista vazia), o comportamento é idêntico ao fluxo sem
 * perfil: condição -&gt; ConditionStrategy, resto -&gt; atacado/varejo.
 * Sem condições de cliente (lista vazia), idem: nenhum cliente casa e
 * o comportamento é idêntico ao fluxo sem ClientStrategy.</p>
 *
 * <p>Quem carrega os perfis, as condições de cliente e as categorias
 * de produto do JSON é quem chama o orquestrador (o
 * desktop/infraestrutura); aqui as listas chegam prontas. O mapa de
 * último palete por produto também vem de fora: a persistência desse
 * estado fica fora do
 * orquestrador e pode começar vazia. Os mapas gerados são uma sugestão
 * do motor — quem bate o martelo é o usuário na interface gráfica, e é
 * lá que o último palete é atualizado.</p>
 *
 * <p>O que o orquestrador carrega uma vez por chamada (e não por
 * pedido): as posições ocupadas do estoque inteiro, para a regra de
 * movimentação do atacado contar bloqueador de qualquer produto.</p>
 *
 * <p>O que o orquestrador NÃO faz (decisão do Allan, 10/12/2026):
 * desacoplar as estratégias dos casos de uso. Isso fica como melhoria
 * futura, depois da primeira versão completa funcionando. Por enquanto
 * as estratégias continuam recebendo ImportPallet/ImportStockBox e
 * buscando o dado.</p>
 */
public class GenerateCollectionMap {

    private final ImportPallet importPallet;
    private final ImportStockBox importStockBox;
    private final PickingConfig config;

    /**
     * Perfis de coleta cadastrados pelo usuário, carregados pelo
     * desktop (JSON) e passados prontos. Lista vazia = nenhum produto
     * tem perfil.
     */
    private final List<CollectionProfile> profiles;

    /**
     * Último palete visitado por produto (chave = código Sankhya do
     * produto, valor = etiqueta do palete). Vem de fora — quem guarda
     * esse estado entre separações é quem chama o orquestrador. Pode
     * começar vazio: sem último palete, a coleta começa do zero.
     */
    private final Map<String, String> lastVisitedPalletByProduct;

    /**
     * Condições de coleta por cliente, carregadas pelo
     * desktop/infraestrutura (JSON) e passadas prontas. Lista vazia =
     * nenhum cliente tem condição. O casamento com o pedido é pelo
     * {@code customerId} (ver {@link #matchingClientCondition}).
     */
    private final List<ClientCondition> clientConditions;

    /**
     * Categorias de produto cadastradas, carregadas pelo
     * desktop/infraestrutura (JSON) e passadas prontas. São a base da
     * condição por categoria da futura ClientStrategy; por enquanto o
     * orquestrador só as guarda, sem usá-las na coleta.
     */
    private final List<ProductCategory> productCategories;

    private final List<PickingMap> generatedMaps = new ArrayList<>();

    /**
     * Mantido só por compatibilidade: sem imports e sem config o
     * {@link #toGenerate(List)} falha com mensagem clara. Usar o
     * construtor completo.
     */
    public GenerateCollectionMap() {
        this(null, null, null, List.of(), Map.of());
    }

    public GenerateCollectionMap(
            ImportPallet importPallet,
            ImportStockBox importStockBox,
            PickingConfig config,
            List<CollectionProfile> profiles,
            Map<String, String> lastVisitedPalletByProduct
    ) {
        this(importPallet, importStockBox, config, profiles,
                lastVisitedPalletByProduct, List.of(), List.of());
    }

    /**
     * Construtor completo, com as condições de cliente e as categorias
     * de produto (base da ClientStrategy). Listas {@code null} viram
     * listas vazias: sem condições de cliente, nenhum cliente casa e o
     * comportamento é idêntico ao construtor sem esses parâmetros.
     */
    public GenerateCollectionMap(
            ImportPallet importPallet,
            ImportStockBox importStockBox,
            PickingConfig config,
            List<CollectionProfile> profiles,
            Map<String, String> lastVisitedPalletByProduct,
            List<ClientCondition> clientConditions,
            List<ProductCategory> productCategories
    ) {
        this.importPallet = importPallet;
        this.importStockBox = importStockBox;
        this.config = config;
        this.profiles = profiles == null ? List.of() : List.copyOf(profiles);
        this.lastVisitedPalletByProduct =
                lastVisitedPalletByProduct == null
                        ? Map.of() : lastVisitedPalletByProduct;
        this.clientConditions = clientConditions == null
                ? List.of() : List.copyOf(clientConditions);
        this.productCategories = productCategories == null
                ? List.of() : List.copyOf(productCategories);
    }

    /**
     * Gera um mapa por pedido, na ordem da lista recebida.
     *
     * @throws IllegalStateException se o orquestrador foi criado sem
     *         ImportPallet/ImportStockBox/PickingConfig
     */
    public void toGenerate(List<InterpretedOrder> orders) throws IOException {
        if (importPallet == null || importStockBox == null || config == null) {
            throw new IllegalStateException(
                    "GenerateCollectionMap precisa de ImportPallet, "
                            + "ImportStockBox e PickingConfig — usar o "
                            + "construtor completo (imports, config, "
                            + "perfis, último palete por produto, "
                            + "condições de cliente, categorias).");
        }

        // Carrega uma vez só: a ocupação da rua vale para todos os
        // pedidos desta separação.
        Set<String> occupiedAddresses = importPallet.occupiedAddresses();

        for (InterpretedOrder order : orders) {
            PickingStrategy strategy = selectStrategy(order, occupiedAddresses);
            PickingMap map = strategy.generated(order, importPallet, importStockBox);
            generatedMaps.add(map);
            afterGenerate(order, map);
        }
    }

    public List<PickingMap> getGeneratedMaps() {
        return List.copyOf(generatedMaps);
    }

    /**
     * Escolha da estratégia, na ordem confirmada pelo Allan:
     * condição (perfil primeiro, senão Condition) -&gt; cliente/categoria
     * -&gt; perfil modo "sempre" -&gt; atacado x varejo global.
     */
    private PickingStrategy selectStrategy(
            InterpretedOrder order,
            Set<String> occupiedAddresses
    ) throws IOException {
        int requestedBoxes = requestedBoxes(order);
        int stockBoxes = stockBoxes(order);

        // 1. Condição de envio no pedido (ex.: frango PAC = 8, FIFO com
        // dias). Antes da Condition genérica, pergunta ao perfil: se
        // algum perfil casar (gatilho + atacado pela regra dele, ou
        // modo "sempre"), a coleta é do perfil; senão, Condition.
        if (order.getExpression() != null) {
            PickingStrategy profileStrategy = resolveProfileStrategy(
                    order, occupiedAddresses, requestedBoxes, stockBoxes);
            if (profileStrategy != null) {
                return profileStrategy;
            }
            return new ConditionStrategy();
        }

        // 2. Cliente com condição por categoria (ClientStrategy,
        // futura): por enquanto o gancho retorna null e o fluxo segue
        // para o perfil "sempre" / atacado-varejo (ver
        // resolveClientStrategy).
        PickingStrategy clientStrategy = resolveClientStrategy(order);
        if (clientStrategy != null) {
            return clientStrategy;
        }

        // 3. Produto com perfil modo "sempre": o perfil assume todos os
        // pedidos do produto, varejo e atacado, pelas regras dele.
        // (Perfil em modo gatilho não casa aqui: sem expressão, nenhum
        // gatilho casa.)
        PickingStrategy profileStrategy = resolveProfileStrategy(
                order, occupiedAddresses, requestedBoxes, stockBoxes);
        if (profileStrategy != null) {
            return profileStrategy;
        }

        // 4. Nada específico: atacado ou varejo, pela PickingConfig
        // global — sem número embutido aqui.
        if (config.isWholesale(requestedBoxes, stockBoxes)) {
            return new WholesaleStrategy(config, occupiedAddresses);
        }
        return new StandardStrategy(
                config, lastVisitedPalletByProduct.get(order.getProduct()));
    }

    /**
     * Casamento do cliente: a primeira condição da lista cujo
     * {@code customerId} é igual ao do pedido. Pedido sem
     * {@code customerId} ({@code null}) nunca casa, e sem condições
     * cadastradas (lista vazia) nenhum cliente casa.
     *
     * @return a condição do cliente do pedido, se houver
     */
    protected Optional<ClientCondition> matchingClientCondition(
            InterpretedOrder order
    ) {
        if (order == null || order.getCustomerId() == null) {
            return Optional.empty();
        }
        return clientConditions.stream()
                .filter(condition -> condition != null
                        && order.getCustomerId()
                        .equals(condition.getCustomerId()))
                .findFirst();
    }

    /**
     * Gancho da ClientStrategy. O casamento do cliente já está pronto
     * ({@link #matchingClientCondition}), mas a lógica de coleta da
     * ClientStrategy ainda não foi definida — por isso, por enquanto,
     * retorna {@code null} mesmo quando o cliente tem condição, e o
     * fluxo segue para o perfil modo "sempre" e depois
     * atacado/varejo, em vez de devolver uma estratégia que gere mapa
     * nulo. Quando a coleta for implementada, este método passa a
     * devolver a ClientStrategy do cliente casado (com as categorias
     * de produto) — sem tocar no selectStrategy nem na ordem do fluxo.
     */
    protected PickingStrategy resolveClientStrategy(InterpretedOrder order) {
        Optional<ClientCondition> clientCondition =
                matchingClientCondition(order);
        if (clientCondition.isEmpty()) {
            return null;
        }
        // TODO(ClientStrategy): cliente casado, mas a coleta dela ainda
        // não foi definida. Retornar null por enquanto para o fluxo
        // seguir (perfil sempre -> atacado/varejo); ao implementar,
        // devolver aqui a ClientStrategy usando
        // clientCondition.get() e productCategories.
        return null;
    }

    /**
     * Pergunta à UserProfileStrategy se algum perfil casa com o pedido
     * — a lógica de casamento mora nela, num lugar só. A estratégia é
     * criada por pedido porque o último palete muda por produto.
     *
     * @return a UserProfileStrategy se algum perfil casar, senão null
     */
    protected PickingStrategy resolveProfileStrategy(
            InterpretedOrder order,
            Set<String> occupiedAddresses,
            int requestedBoxes,
            int stockBoxes
    ) {
        if (profiles.isEmpty()) {
            return null;
        }
        UserProfileStrategy profileStrategy = new UserProfileStrategy(
                profiles,
                occupiedAddresses,
                lastVisitedPalletByProduct.get(order.getProduct()));
        return profileStrategy
                .matchingProfile(order, requestedBoxes, stockBoxes)
                .isPresent() ? profileStrategy : null;
    }

    /**
     * Caixas pedidas: need (kg) / peso líquido da caixa de referência
     * (primeira caixa do produto com peso &gt; 0), arredondado — igual
     * à conversão que as estratégias fazem por dentro. Sem caixa de
     * referência não dá para converter: devolve 0 e a estratégia
     * escolhida devolve o mapa sem paletes (requestedBoxes null).
     */
    private int requestedBoxes(InterpretedOrder order) throws IOException {
        List<StockBox> boxes = importStockBox.StockBoxLoadAll(order.getProduct());
        if (boxes != null) {
            for (StockBox box : boxes) {
                if (box != null && box.getNetWeight() != null
                        && box.getNetWeight() > 0) {
                    return Math.max(1,
                            (int) Math.round(order.getNeed() / box.getNetWeight()));
                }
            }
        }
        return 0;
    }

    /**
     * Estoque do produto em caixas: soma do Total Caixas
     * (expectedBoxCount) dos paletes do produto. É a base do percentual
     * da regra de atacado, global e dos perfis.
     *
     * <p>ATENÇÃO: palletLoadAll(order.getProduct()) espera o código
     * Sankhya. Se o produto vier com apontamento diferente (ex.:
     * 3902 / 200022), a conversão Sankhya -&gt; apontamento pelo
     * IdIntegration precisa acontecer antes.</p>
     */
    private int stockBoxes(InterpretedOrder order) throws IOException {
        int stockBoxes = 0;
        List<Pallet> pallets = importPallet.palletLoadAll(order.getProduct());
        if (pallets != null) {
            for (Pallet pallet : pallets) {
                if (pallet != null) {
                    stockBoxes += pallet.getExpectedBoxCount();
                }
            }
        }
        return stockBoxes;
    }

    /**
     * Gancho pós-geração, hoje sem efeito de propósito: os mapas
     * gerados são só uma sugestão do motor. A decisão final — inclusive
     * qual palete vira o último visitado do produto — acontece depois,
     * na interface gráfica, fora do orquestrador.
     */
    protected void afterGenerate(InterpretedOrder order, PickingMap map) {
        // Sem efeito: atualizar o último palete fica fora daqui.
    }
}


