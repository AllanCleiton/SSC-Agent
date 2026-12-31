package com.allancleitonppma.sscagent.application.pickingStrategies;

import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.clientEntities.ClientCondition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.io.IOException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Estratégia do cliente com condição cadastrada ({@link ClientCondition}),
 * desenho confirmado pelo Allan em 16/12/2026.
 *
 * <p>É a coleta padrão (varejo da {@link StandardStrategy} / atacado da
 * WholesaleStrategy e da {@link UserProfileStrategy}) com uma única troca:
 * a validade mínima não vem das frações globais da {@link PickingConfig}
 * (1/3 no varejo, 2/3 no atacado), e sim do percentual do cliente. Todo o
 * resto — classificação atacado x varejo, facilidade de acesso, rua base,
 * troca de rua, movimentação máxima e parcial — continua vindo da
 * {@link PickingConfig} global e das regras das estratégias irmãs.</p>
 *
 * <p>Como o mínimo do cliente é calculado:</p>
 * <ul>
 *   <li>a categoria do produto é a primeira da lista cujos
 *       {@code productsContents} contêm o código do pedido
 *       ({@code order.getProduct()});</li>
 *   <li>o percentual é {@code clientCondition.percentualPara(categoria)}:
 *       {@code conditionAll} ligado ignora o mapa por categoria e usa o
 *       percentual geral; desligado usa a entrada da categoria, com o
 *       geral como reserva; produto sem categoria cai direto no geral;</li>
 *   <li>a base é o {@code shelfLife} (vida útil) da categoria; sem
 *       categoria, ou com {@code shelfLife} {@code null}, a base é os
 *       Dias Prod da caixa de referência;</li>
 *   <li>validade mínima = {@code floor(base * percentual / 100)}. Ex.:
 *       bacon com vida útil de 90 dias e percentual de 80% → só paletes
 *       com pelo menos 72 dias a vencer, no varejo e no atacado.</li>
 * </ul>
 *
 * <p>Sem percentual aplicável (sem entrada no mapa e sem percentual
 * geral), esta estratégia não assume a coleta: {@link #generated} devolve
 * o mapa vazio, não satisfeito, com o deficit em caixas. Na prática o
 * orquestrador nem chama aqui nesse caso — ele pergunta antes com
 * {@link #hasPercentualFor} e, sem percentual, segue o fluxo normal
 * (perfil modo "sempre", depois atacado/varejo). O mapa vazio é só a
 * rede de segurança para chamada direta.</p>
 *
 * <p>A necessidade chega em kg e é convertida uma única vez para caixas
 * pedidas usando o peso líquido de uma caixa de referência do produto,
 * igual às irmãs: {@code caixasPedidas = round(need / pesoCaixaReferencia)}.
 * A classificação atacado x varejo é a global,
 * {@code config.isWholesale(caixasPedidas, estoqueDoProduto)}.</p>
 *
 * <p>Varejo: último palete visitado primeiro (sem reaplicar o mínimo do
 * cliente — padrão da StandardStrategy: o último palete nunca está abaixo
 * do mínimo), depois facilidade de acesso ({@code Address.peso}), mais
 * velho na mesma facilidade, empate menos caixas; o parcial é o último
 * palete onde a coleta parar.</p>
 *
 * <p>Atacado: mesmo algoritmo da WholesaleStrategy/UserProfileStrategy —
 * rua base com mais caixas elegíveis, troca de rua só por palete pelo
 * menos {@code streetChangePercent} da config mais velho que o mais velho
 * da base, movimentação menor que {@code maxMovement} da config contando
 * bloqueadores de qualquer produto (via {@code occupiedAddresses}),
 * parcial sendo o mais novo dos pegos e fallback para a ordem PADRÃO
 * (facilidade, mais velho, menos caixas) quando a movimentação trava o
 * plano. O último palete não entra no atacado, igual à WholesaleStrategy.</p>
 *
 * <p>Esta estratégia apenas planeja a coleta e monta o {@link PickingMap},
 * sem marcar caixas nem alterar o estoque: {@code map.boxes} fica vazio e
 * o deficit do mapa é em quantidade de caixas.</p>
 */
public class ClientStrategy implements PickingStrategy {

    private static final Pattern ADDRESS_PATTERN =
            Pattern.compile("^CAM(\\d{2})R(\\d{2})A(\\d{2})([ABC])$");

    /** Regras globais de picking (classificação, troca de rua,
     *  movimentação). Obrigatória: nenhum número de regra vive embutido
     *  nesta classe. As frações de validade da config NÃO são usadas
     *  aqui — o mínimo é o percentual do cliente. */
    private final PickingConfig config;

    /** Condição cadastrada do cliente dono do pedido. */
    private final ClientCondition clientCondition;

    /** Categorias de produto cadastradas, na ordem de cadastro: a
     *  primeira que contém o produto é a categoria dele. */
    private final List<ProductCategory> productCategories;

    /**
     * Endereços ocupados no formato original ({@code CAMnnRnnAnnX}),
     * incluindo paletes de outros produtos, para a regra de movimentação
     * do atacado contar bloqueador de qualquer produto. Montados pelo
     * orquestrador a partir da planilha Pallet inteira.
     */
    private final Set<String> occupiedAddresses;

    /** ID do último palete visitado do produto, para o varejo. */
    private final String lastVisitedPalletId;

    /**
     * @param config configuração global das regras (PickingConfig),
     *               carregada do arquivo — não pode ser null; sem config
     *               a estratégia nem é criada
     * @param clientCondition condição do cliente casado com o pedido;
     *                        {@code null} é tratado como cliente sem
     *                        percentual (mapa vazio, deficit em caixas),
     *                        mas o orquestrador só cria esta estratégia
     *                        com a condição casada e com percentual
     * @param productCategories categorias de produto cadastradas;
     *                          {@code null} significa nenhuma categoria
     *                          (o percentual geral vale, sobre os Dias
     *                          Prod da caixa de referência)
     * @param occupiedAddresses endereços ocupados no formato original
     *                          ({@code CAMnnRnnAnnX}), só posições com
     *                          palete com caixas, de qualquer produto;
     *                          {@code null} ou vazio significa sem
     *                          ocupação externa
     * @param lastVisitedPalletId ID do último palete visitado do produto,
     *                            para o varejo; {@code null} quando ainda
     *                            não houve coleta
     */
    public ClientStrategy(
            PickingConfig config,
            ClientCondition clientCondition,
            List<ProductCategory> productCategories,
            Set<String> occupiedAddresses,
            String lastVisitedPalletId
    ) {
        this.config = Objects.requireNonNull(config,
                "PickingConfig é obrigatória — carregar do picking-config.json");
        this.clientCondition = clientCondition;
        this.productCategories = productCategories == null
                ? List.of() : List.copyOf(productCategories);
        this.occupiedAddresses = occupiedAddresses == null
                ? Set.of() : Set.copyOf(occupiedAddresses);
        this.lastVisitedPalletId = lastVisitedPalletId;
    }

    /**
     * O cliente tem percentual aplicável para este produto? É a pergunta
     * que o orquestrador faz para decidir o roteamento — sem percentual,
     * a ClientStrategy não assume e o fluxo segue o normal (perfil modo
     * "sempre", depois atacado/varejo).
     *
     * <p>Aplica a mesma regra de {@link #generated}: categoria é a
     * primeira cujos {@code productsContents} contêm o produto, e o
     * percentual é {@code percentualPara(categoria)} (conditionAll ligado
     * ignora o mapa; sem categoria cai no geral).</p>
     *
     * @param clientCondition condição do cliente casado, ou {@code null}
     * @param productCategories categorias cadastradas, ou {@code null}
     * @param product código do produto do pedido
     * @return {@code true} se houver percentual para coletar
     */
    public static boolean hasPercentualFor(
            ClientCondition clientCondition,
            List<ProductCategory> productCategories,
            String product
    ) {
        if (clientCondition == null) {
            return false;
        }
        ProductCategory category = categoryFor(productCategories, product);
        return clientCondition.percentualPara(category).isPresent();
    }

    /**
     * Categoria do produto: a primeira da lista cujos
     * {@code productsContents} contêm o código. Sem categoria (ou lista
     * vazia/{@code null}), retorna {@code null} e quem chama cai no
     * percentual geral sobre os Dias Prod.
     */
    private static ProductCategory categoryFor(
            List<ProductCategory> productCategories,
            String product
    ) {
        if (productCategories == null || product == null) {
            return null;
        }
        for (ProductCategory category : productCategories) {
            if (category != null
                    && category.getProductsContents() != null
                    && category.getProductsContents().contains(product)) {
                return category;
            }
        }
        return null;
    }

    @Override
    public PickingMap generated(
            InterpretedOrder order,
            ImportPallet importPallet,
            ImportStockBox importStockBox
    ) throws IOException {
        PickingMap map = new PickingMap();
        map.getOrders().add(order);

        if (order.getNeed() <= 0) {
            map.setRequestedBoxes(0);
            map.setPlannedBoxes(0);
            map.orderSatisfied();
            return map;
        }

        List<StockBox> productBoxes = loadProductBoxes(order, importStockBox);
        StockBox referenceBox = referenceBox(productBoxes);
        if (referenceBox == null) {
            // Sem caixa de referência válida não dá para converter o need
            // em caixas nem saber os Dias Prod da base do mínimo. Igual
            // às irmãs: mapa sem paletes, orderSatisfied=false e
            // deficit=null (não é falta de estoque, é falta de
            // referência).
            map.setRequestedBoxes(null);
            map.orderSatisfied();
            return map;
        }

        int requestedBoxes = Math.max(1,
                (int) Math.round(order.getNeed() / referenceBox.getNetWeight()));
        int productionDays = (int) ChronoUnit.DAYS.between(
                referenceBox.getProductionDate(),
                referenceBox.getExpirationDate());
        map.setRequestedBoxes(requestedBoxes);

        ProductCategory category = categoryFor(productCategories, order.getProduct());
        Optional<Integer> percentual = clientCondition == null
                ? Optional.empty()
                : clientCondition.percentualPara(category);
        if (percentual.isEmpty()) {
            // Sem percentual o cliente não assume a coleta. O
            // orquestrador nem chama aqui nesse caso (hasPercentualFor);
            // em chamada direta, mapa vazio, não satisfeito, deficit em
            // caixas — nunca inventar um mínimo.
            map.setPlannedBoxes(0);
            map.orderSatisfied();
            return map;
        }

        // Validade mínima do cliente: floor(base * percentual / 100),
        // base = shelfLife da categoria, ou Dias Prod da caixa de
        // referência sem categoria / shelfLife null. Vale igual no
        // varejo e no atacado — é a única troca em relação às irmãs.
        long baseDays = category != null && category.getShelfLife() != null
                ? category.getShelfLife()
                : productionDays;
        long minimumDays = (baseDays * percentual.get()) / 100;

        // Carimba a regra no mapa: é assim que a apresentação sabe que
        // este é um pedido especial de cliente com regra e mostra
        // sequência + cliente + regra no cabeçalho, para o pessoal da
        // coleta física saber de quem são as caixas.
        map.setClientRuleDescription(
                "validade mínima de " + percentual.get() + "% da vida útil"
                        + (category != null && category.getCategoryName() != null
                        ? " (" + category.getCategoryName() + ")" : "")
                        + " (mín. " + minimumDays + " dias a vencer)");

        List<Pallet> loadedPallets = loadPallets(order, importPallet);
        int stockBoxes = 0;
        for (Pallet pallet : loadedPallets) {
            stockBoxes += Math.max(0, pallet.getExpectedBoxCount());
        }
        if (stockBoxes <= 0) {
            stockBoxes = productBoxes.size();
        }

        if (config.isWholesale(requestedBoxes, stockBoxes)) {
            collectWholesale(loadedPallets, requestedBoxes, minimumDays, map);
        } else {
            collectRetail(importPallet, loadedPallets,
                    requestedBoxes, minimumDays, map);
        }

        // O PickingMap compara caixas planejadas x caixas pedidas e o
        // deficit sai em quantidade de caixas.
        map.orderSatisfied();
        return map;
    }

    // ------------------------------------------------------------------
    // Varejo (mesma lógica da StandardStrategy, mínimo do cliente)
    // ------------------------------------------------------------------

    /**
     * Varejo com o mínimo do cliente: último palete primeiro, depois
     * facilidade de acesso (Address.peso), mais velho na mesma
     * facilidade, empate menos caixas; o parcial é o último palete onde
     * a coleta parar.
     */
    private void collectRetail(
            ImportPallet importPallet,
            List<Pallet> loadedPallets,
            int requestedBoxes,
            long minimumDays,
            PickingMap map
    ) throws IOException {
        Pallet lastVisited = loadLastVisitedPallet(importPallet);

        List<Pallet> candidates = new ArrayList<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            if (lastVisited != null
                    && lastVisitedPalletId.equals(pallet.getPalletID())) {
                continue;
            }
            if (!hasValidAddress(pallet)) {
                continue;
            }
            if (pallet.getDaysToExpire() < minimumDays) {
                continue;
            }
            candidates.add(pallet);
        }
        candidates.sort(Comparator
                .comparingInt(ClientStrategy::accessWeight)
                .thenComparingInt(Pallet::getDaysToExpire)
                .thenComparingInt(Pallet::getExpectedBoxCount));

        // Último palete primeiro (continuidade da coleta anterior), sem
        // reaplicar o mínimo do cliente: padrão da StandardStrategy —
        // pela regra do Allan, o último palete nunca está abaixo do
        // mínimo.
        List<Pallet> collectionOrder = new ArrayList<>();
        if (lastVisited != null) {
            collectionOrder.add(lastVisited);
        }
        collectionOrder.addAll(candidates);

        int remainingBoxes = requestedBoxes;
        int plannedBoxes = 0;
        for (Pallet pallet : collectionOrder) {
            if (remainingBoxes <= 0) {
                break;
            }
            int boxesTaken = Math.min(pallet.getExpectedBoxCount(), remainingBoxes);
            map.getPallets().add(pallet);
            plannedBoxes += boxesTaken;
            remainingBoxes -= boxesTaken;
            if (boxesTaken < pallet.getExpectedBoxCount()) {
                map.setPalletToRemoveBoxes(pallet);
                map.setQuantityToRemove(boxesTaken);
            }
        }
        map.setPlannedBoxes(plannedBoxes);
    }

    // ------------------------------------------------------------------
    // Atacado (mesmo algoritmo da Wholesale/UserProfile, números da
    // PickingConfig global e mínimo do cliente)
    // ------------------------------------------------------------------

    /**
     * Atacado com o mínimo do cliente: rua base (mais caixas elegíveis,
     * empate menor câmara/rua), plano rua base -> outras ruas pelo menos
     * streetChangePercent da config mais velhas que o mais velho da base
     * -> demais, movimentação menor que maxMovement da config contando
     * bloqueadores de qualquer produto e parcial sendo o mais novo dos
     * pegos.
     */
    private void collectWholesale(
            List<Pallet> loadedPallets,
            int requestedBoxes,
            long minimumDays,
            PickingMap map
    ) {
        List<Candidate> eligible = new ArrayList<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            ParsedAddress address = parseAddress(pallet);
            if (address == null) {
                // Sem endereço no formato CAMnnRnnAnnX não dá para aplicar
                // as regras de rua e movimentação com segurança.
                continue;
            }
            if (pallet.getDaysToExpire() < minimumDays) {
                continue;
            }
            eligible.add(new Candidate(pallet, address));
        }
        if (eligible.isEmpty()) {
            map.setPlannedBoxes(0);
            return;
        }

        List<Candidate> planOrder = planOrder(eligible);
        List<Candidate> selected = selectCandidates(planOrder,
                occupiedPositions(loadedPallets),
                normalizeOccupiedAddresses(occupiedAddresses),
                requestedBoxes);
        applyWholesaleSelection(requestedBoxes, selected, map);
    }

    private record StreetKey(int chamber, int street) {
    }

    private record PositionKey(StreetKey streetKey, int level, char depth) {
        String original() {
            return String.format(Locale.ROOT, "CAM%02dR%02dA%02d%c",
                    streetKey.chamber(), streetKey.street(), level, depth);
        }
    }

    private record ParsedAddress(String original, int chamber, int street,
                                 int level, char depth) {
        StreetKey streetKey() {
            return new StreetKey(chamber, street);
        }

        PositionKey positionKey() {
            return new PositionKey(streetKey(), level, depth);
        }
    }

    private static final class Candidate {
        private final Pallet pallet;
        private final ParsedAddress address;
        private int planIndex;

        Candidate(Pallet pallet, ParsedAddress address) {
            this.pallet = pallet;
            this.address = address;
        }

        int boxCount() {
            return pallet.getExpectedBoxCount();
        }

        int daysToExpire() {
            return pallet.getDaysToExpire();
        }
    }

    /**
     * Ordem do plano: rua base (mais caixas elegíveis, empate menor
     * câmara/rua), outras ruas pelo menos streetChangePercent da config
     * mais velhas que o mais velho da base e demais ruas. Dentro de cada
     * grupo, mais velho primeiro e, no empate, menos caixas.
     */
    private List<Candidate> planOrder(List<Candidate> eligible) {
        Map<StreetKey, Integer> boxesByStreet = new HashMap<>();
        for (Candidate candidate : eligible) {
            boxesByStreet.merge(candidate.address.streetKey(),
                    candidate.boxCount(), Integer::sum);
        }

        List<StreetKey> streets = new ArrayList<>(boxesByStreet.keySet());
        streets.sort(Comparator
                .comparingInt(StreetKey::chamber)
                .thenComparingInt(StreetKey::street));

        StreetKey baseStreet = null;
        int baseBoxes = -1;
        for (StreetKey street : streets) {
            int boxes = boxesByStreet.get(street);
            if (baseStreet == null || boxes > baseBoxes) {
                baseStreet = street;
                baseBoxes = boxes;
            }
        }

        int baseOldestDays = Integer.MAX_VALUE;
        for (Candidate candidate : eligible) {
            if (candidate.address.streetKey().equals(baseStreet)) {
                baseOldestDays = Math.min(baseOldestDays, candidate.daysToExpire());
            }
        }
        // Limite da troca de rua, da config: palete de outra rua só entra
        // no grupo prioritário se for pelo menos streetChangePercent mais
        // velho que o mais velho da rua base (16% -> 84% dos dias).
        long streetChangeLimit = Math.floorDiv(
                (100L - config.getStreetChangePercent()) * baseOldestDays, 100L);

        List<Candidate> base = new ArrayList<>();
        List<Candidate> olderOtherStreets = new ArrayList<>();
        List<Candidate> others = new ArrayList<>();
        for (Candidate candidate : eligible) {
            if (candidate.address.streetKey().equals(baseStreet)) {
                base.add(candidate);
            } else if (candidate.daysToExpire() <= streetChangeLimit) {
                olderOtherStreets.add(candidate);
            } else {
                others.add(candidate);
            }
        }

        Comparator<Candidate> oldestFirst = Comparator
                .comparingInt(Candidate::daysToExpire)
                .thenComparingInt(Candidate::boxCount)
                .thenComparing(candidate -> candidate.address.original())
                .thenComparing(candidate -> candidate.pallet.getPalletID(),
                        Comparator.nullsLast(String::compareTo));
        base.sort(oldestFirst);
        olderOtherStreets.sort(oldestFirst);
        others.sort(oldestFirst);

        List<Candidate> planOrder = new ArrayList<>(eligible.size());
        planOrder.addAll(base);
        planOrder.addAll(olderOtherStreets);
        planOrder.addAll(others);
        for (int i = 0; i < planOrder.size(); i++) {
            planOrder.get(i).planIndex = i;
        }
        return planOrder;
    }

    /**
     * Seleciona paletes inteiros seguindo o plano e a movimentação máxima
     * da config. Membros do plano inicial (prefixo até cobrir o pedido) e
     * paletes já selecionados não contam como bloqueadores. Custo maior
     * ou igual à movimentação máxima descarta o candidato por enquanto;
     * descartados são retestados após cada coleta confirmada. Se nenhum
     * restante passar, o restante cai para a ordem PADRÃO (facilidade,
     * mais velho, menos caixas).
     */
    private List<Candidate> selectCandidates(
            List<Candidate> planOrder,
            Set<PositionKey> productOccupiedPositions,
            Set<String> occupiedAddresses,
            int requestedBoxes
    ) {
        Set<String> excludedAddresses = new HashSet<>();
        int plannedBoxes = 0;
        for (Candidate candidate : planOrder) {
            if (plannedBoxes >= requestedBoxes) {
                break;
            }
            excludedAddresses.add(candidate.address.original());
            plannedBoxes += candidate.boxCount();
        }

        List<Candidate> selected = new ArrayList<>();
        Set<Pallet> selectedPallets = identitySet();
        int selectedBoxes = 0;

        while (selectedBoxes < requestedBoxes) {
            boolean progressed = false;
            for (Candidate candidate : planOrder) {
                if (selectedPallets.contains(candidate.pallet)) {
                    continue;
                }
                int cost = movementCost(candidate, productOccupiedPositions,
                        occupiedAddresses, excludedAddresses);
                if (cost >= config.getMaxMovement()) {
                    continue;
                }
                selected.add(candidate);
                selectedPallets.add(candidate.pallet);
                excludedAddresses.add(candidate.address.original());
                selectedBoxes += candidate.boxCount();
                progressed = true;
                break; // recomeça: retesta descartados após esta coleta
            }
            if (!progressed) {
                break;
            }
        }

        if (selectedBoxes < requestedBoxes) {
            List<Candidate> remaining = new ArrayList<>();
            for (Candidate candidate : planOrder) {
                if (!selectedPallets.contains(candidate.pallet)) {
                    remaining.add(candidate);
                }
            }
            remaining.sort(Comparator
                    .comparingInt((Candidate candidate) -> accessWeight(candidate.pallet))
                    .thenComparingInt(Candidate::daysToExpire)
                    .thenComparingInt(Candidate::boxCount)
                    .thenComparing(candidate -> candidate.address.original())
                    .thenComparing(candidate -> candidate.pallet.getPalletID(),
                            Comparator.nullsLast(String::compareTo)));

            for (Candidate candidate : remaining) {
                if (selectedBoxes >= requestedBoxes) {
                    break;
                }
                selected.add(candidate);
                selectedPallets.add(candidate.pallet);
                excludedAddresses.add(candidate.address.original());
                selectedBoxes += candidate.boxCount();
            }
        }

        return selected;
    }

    /**
     * Custo de movimentação: posições bloqueadoras da mesma rua ocupadas,
     * seja pela ocupação completa (qualquer produto), seja por paletes do
     * produto ainda na rua. Membros do plano inicial e selecionados saem
     * da conta; a posição do alvo nunca bloqueia ela mesma.
     */
    private int movementCost(
            Candidate candidate,
            Set<PositionKey> productOccupiedPositions,
            Set<String> occupiedAddresses,
            Set<String> excludedAddresses
    ) {
        int cost = 0;
        for (PositionKey blocker : blockerPositions(candidate.address)) {
            String blockerAddress = blocker.original();
            if (excludedAddresses.contains(blockerAddress)) {
                continue;
            }
            if (occupiedAddresses.contains(blockerAddress)
                    || productOccupiedPositions.contains(blocker)) {
                cost++;
            }
        }
        return cost;
    }

    /**
     * Posições que precisam ser movimentadas para alcançar o alvo:
     * {@code NA} nenhuma; {@code NB} {@code 1A..NA}; {@code NC}
     * {@code 1A..NA} e {@code 1B..NB}, sempre na mesma rua.
     */
    private Set<PositionKey> blockerPositions(ParsedAddress target) {
        Set<PositionKey> blockers = new HashSet<>();
        if (target.depth() == 'A') {
            return blockers;
        }
        for (int level = 1; level <= target.level(); level++) {
            blockers.add(new PositionKey(target.streetKey(), level, 'A'));
            if (target.depth() == 'C') {
                blockers.add(new PositionKey(target.streetKey(), level, 'B'));
            }
        }
        return blockers;
    }

    /**
     * Aplica a seleção ao mapa, com o parcial sendo o palete mais novo
     * entre os pegos: os demais entram inteiros e o mais novo fornece só
     * as caixas que faltam. Se os demais já cobrirem o pedido sem o mais
     * novo, ele sai da seleção e a verificação se repete. Estoque
     * insuficiente: todos inteiros, sem parcial, deficit em caixas.
     */
    private void applyWholesaleSelection(
            int requestedBoxes,
            List<Candidate> selected,
            PickingMap map
    ) {
        List<Candidate> working = new ArrayList<>(selected);
        int totalBoxes = 0;
        for (Candidate candidate : working) {
            totalBoxes += candidate.boxCount();
        }

        Candidate partial = null;
        int quantityToRemove = 0;

        while (totalBoxes > requestedBoxes && !working.isEmpty()) {
            Candidate newest = newestOf(working);
            int othersBoxes = totalBoxes - newest.boxCount();
            if (othersBoxes >= requestedBoxes) {
                working.remove(newest);
                totalBoxes = othersBoxes;
                continue;
            }
            partial = newest;
            quantityToRemove = requestedBoxes - othersBoxes;
            break;
        }

        for (Candidate candidate : working) {
            map.getPallets().add(candidate.pallet);
        }
        if (partial != null) {
            map.setPalletToRemoveBoxes(partial.pallet);
            map.setQuantityToRemove(quantityToRemove);
            map.setPlannedBoxes(requestedBoxes);
        } else {
            map.setPlannedBoxes(totalBoxes);
        }
    }

    /** Palete mais novo entre os pegos; no empate, o último do plano. */
    private Candidate newestOf(List<Candidate> candidates) {
        Candidate newest = null;
        for (Candidate candidate : candidates) {
            if (newest == null
                    || candidate.daysToExpire() > newest.daysToExpire()
                    || (candidate.daysToExpire() == newest.daysToExpire()
                    && candidate.planIndex > newest.planIndex)) {
                newest = candidate;
            }
        }
        return newest;
    }

    // ------------------------------------------------------------------
    // Carga de dados e utilidades (mesmo padrão das estratégias irmãs)
    // ------------------------------------------------------------------

    /**
     * Caixas do produto (chave Sankhya). Servem para a caixa de referência
     * (conversão kg -> caixas e Dias Prod da base sem categoria).
     */
    private List<StockBox> loadProductBoxes(
            InterpretedOrder order,
            ImportStockBox importStockBox
    ) throws IOException {
        if (importStockBox == null) {
            return List.of();
        }
        List<StockBox> boxes = importStockBox.StockBoxLoadAll(order.getProduct());
        return boxes == null ? List.of() : boxes;
    }

    /**
     * Caixa de referência: a primeira do produto com peso líquido positivo
     * e datas de fabricação/validade preenchidas.
     */
    private StockBox referenceBox(List<StockBox> productBoxes) {
        for (StockBox box : productBoxes) {
            if (box != null
                    && box.getNetWeight() != null
                    && box.getNetWeight() > 0
                    && box.getProductionDate() != null
                    && box.getExpirationDate() != null
                    && box.getExpirationDate().isAfter(box.getProductionDate())) {
                return box;
            }
        }
        return null;
    }

    /**
     * Paletes do produto (chave Sankhya), sem duplicados pelo ID. A mesma
     * lista alimenta a seleção, o estoque do produto e a ocupação física
     * da rua para a regra de movimentação.
     */
    private List<Pallet> loadPallets(
            InterpretedOrder order,
            ImportPallet importPallet
    ) throws IOException {
        List<Pallet> loaded = new ArrayList<>();
        if (importPallet == null) {
            return loaded;
        }
        List<Pallet> pallets = importPallet.palletLoadAll(order.getEtiquetteCode());
        if (pallets == null) {
            return loaded;
        }

        Set<String> seenIds = new HashSet<>();
        for (Pallet pallet : pallets) {
            if (pallet == null) {
                continue;
            }
            if (pallet.getPalletID() != null && !seenIds.add(pallet.getPalletID())) {
                continue;
            }
            loaded.add(pallet);
        }
        return loaded;
    }

    /**
     * Último palete visitado, para o varejo. Se o ID for nulo, o palete
     * não existir ou não tiver caixas, retorna {@code null} e a coleta
     * segue direto pelas regras de varejo. Não reaplica o mínimo do
     * cliente (padrão da StandardStrategy).
     */
    private Pallet loadLastVisitedPallet(ImportPallet importPallet)
            throws IOException {
        if (lastVisitedPalletId == null || importPallet == null) {
            return null;
        }
        Pallet pallet = importPallet.LoadPallet(lastVisitedPalletId);
        if (pallet == null || pallet.getExpectedBoxCount() <= 0) {
            return null;
        }
        return pallet;
    }

    /** Posições ocupadas pelos paletes do produto carregados, com caixas
     *  e endereço parseável, mesmo abaixo do mínimo do cliente —
     *  bloqueiam a rua do mesmo jeito. */
    private Set<PositionKey> occupiedPositions(List<Pallet> loadedPallets) {
        Set<PositionKey> occupied = new HashSet<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet == null || pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            ParsedAddress address = parseAddress(pallet);
            if (address != null) {
                occupied.add(address.positionKey());
            }
        }
        return occupied;
    }

    private Set<String> normalizeOccupiedAddresses(Set<String> addresses) {
        Set<String> normalized = new HashSet<>();
        for (String address : addresses) {
            if (address == null || address.isBlank()) {
                continue;
            }
            String candidate = address.trim().toUpperCase(Locale.ROOT);
            Matcher matcher = ADDRESS_PATTERN.matcher(candidate);
            if (matcher.matches() && Integer.parseInt(matcher.group(3)) > 0) {
                normalized.add(candidate);
            }
        }
        return normalized;
    }

    /**
     * Extrai câmara, rua, nível e profundidade de {@code address.original}
     * no formato {@code CAMnnRnnAnnX}. Retorna {@code null} para endereço
     * ausente, "SEM ENDEREÇO" ou fora do formato.
     */
    private ParsedAddress parseAddress(Pallet pallet) {
        if (pallet.getAddress() == null
                || pallet.getAddress().getOriginal() == null
                || pallet.getAddress().getOriginal().isBlank()) {
            return null;
        }
        String original = pallet.getAddress().getOriginal()
                .trim()
                .toUpperCase(Locale.ROOT);
        if (original.contains("SEM ENDEREÇO")
                || original.contains("SEM ENDERECO")) {
            return null;
        }
        Matcher matcher = ADDRESS_PATTERN.matcher(original);
        if (!matcher.matches()) {
            return null;
        }
        int chamber = Integer.parseInt(matcher.group(1));
        int street = Integer.parseInt(matcher.group(2));
        int level = Integer.parseInt(matcher.group(3));
        char depth = matcher.group(4).charAt(0);
        if (level <= 0) {
            return null;
        }
        return new ParsedAddress(original, chamber, street, level, depth);
    }

    private boolean hasValidAddress(Pallet pallet) {
        return pallet.getAddress() != null
                && isValidOriginal(pallet.getAddress().getOriginal());
    }

    private boolean isValidOriginal(String original) {
        if (original == null || original.isBlank()) {
            return false;
        }
        String upper = original.toUpperCase(Locale.ROOT);
        return !upper.contains("SEM ENDEREÇO")
                && !upper.contains("SEM ENDERECO");
    }

    private static int accessWeight(Pallet pallet) {
        if (pallet.getAddress() != null && pallet.getAddress().getPeso() != null) {
            return pallet.getAddress().getPeso();
        }
        return Integer.MAX_VALUE;
    }

    private static Set<Pallet> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }
}
