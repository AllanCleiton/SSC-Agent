package com.allancleitonppma.sscagent.application.pickingStrategies;

import com.allancleitonppma.sscagent.application.model.CollectionProfile;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Condition;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;
import com.allancleitonppma.sscagent.domain.model.enums.ConditionType;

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
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Estratégia dos perfis de coleta ({@link CollectionProfile}): quando um
 * produto tem perfil, a coleta dele segue as regras exclusivas do perfil
 * — frações de validade, movimentação máxima, troca de rua e regra de
 * atacado próprias — em vez das regras globais da PickingConfig. Por isso
 * esta estratégia NÃO recebe PickingConfig: quem traz os números é o
 * perfil.
 *
 * <p>A lógica de casamento mora aqui, num lugar só: o orquestrador
 * pergunta {@link #matchingProfile(InterpretedOrder, int, int)} e, se
 * algum perfil casar, chama esta estratégia. A regra de casamento
 * (desenho do Allan, 13/12/2026):</p>
 * <ul>
 *   <li>perfil em modo {@code ALWAYS} casa com todo pedido do produto,
 *       qualquer quantidade — assume tudo daquele produto;</li>
 *   <li>perfil em modo {@code TRIGGER_MATCHES} só casa se algum gatilho
 *       casar com a condição do pedido E a quantidade for de atacado
 *       pela regra do próprio perfil. Gatilho com quantidade de varejo
 *       NÃO casa aqui: segue para a ConditionStrategy.</li>
 * </ul>
 * <p>Se mais de um perfil casar, vale o primeiro da lista.</p>
 *
 * <p>É esta regra que resolve o frango em quantidade de atacado com
 * condição de tamanho: pedido 11046 com {@code PAC = 8} em quantidade de
 * atacado casa com o perfil do frango e coleta pelas regras de atacado
 * do perfil, pegando só paletes com 8 pacotes por caixa — em vez de cair
 * inteiro na ConditionStrategy, que só vai pelas posições mais fáceis.</p>
 *
 * <p>Dois modos de busca, definidos no perfil:</p>
 * <ul>
 *   <li><b>Por palete</b> (ex.: 11046): a condição CONTA. Se a expressão
 *       tem condição {@code PAC}, só entram paletes com aquela quantidade
 *       de pacotes por caixa (palete de frango não mistura tamanhos).
 *       Quantidade de atacado: algoritmo de atacado sobre os paletes
 *       filtrados (validade mínima pela fração de atacado do perfil, rua
 *       base, troca de rua pelo percentual do perfil, movimentação máxima
 *       do perfil contando bloqueadores de qualquer produto, parcial é o
 *       mais novo dos pegos). Quantidade de varejo (só acontece no modo
 *       {@code ALWAYS}): regras de varejo do perfil (último palete
 *       primeiro, facilidade de acesso, mais velho na mesma facilidade,
 *       empate menos caixas, validade mínima pela fração de varejo do
 *       perfil, parcial é o último onde a coleta para). O filtro PAC vale
 *       nos dois casos.</li>
 *   <li><b>Por caixa individual</b> (ex.: 5020): a condição é IGNORADA;
 *       quem manda são as frações do perfil. Coleta caixa a caixa, a mais
 *       velha primeiro (menor Dias a Vencer), respeitando a fração de
 *       validade do perfil conforme a quantidade (varejo ou atacado pela
 *       regra do perfil). O intuito é acabar primeiro com o produto que
 *       está velho no estoque, seguindo regras diferentes das globais.</li>
 * </ul>
 * <p>Se o perfil marcar os dois modos de busca, a busca por palete tem
 * prioridade.</p>
 *
 * <p>A necessidade chega em kg e é convertida uma única vez para caixas
 * pedidas usando o peso líquido de uma caixa de referência do produto,
 * igual às estratégias irmãs:
 * {@code caixasPedidas = round(need / pesoCaixaReferencia)}. Sem caixa de
 * referência válida, o mapa volta sem paletes/caixas, com
 * {@code orderSatisfied=false} e {@code deficit=null}.</p>
 *
 * <p>Esta estratégia apenas planeja a coleta e monta o {@link PickingMap},
 * sem marcar caixas nem alterar o estoque. O deficit do mapa é em
 * quantidade de caixas.</p>
 */
public class UserProfileStrategy implements PickingStrategy {

    private static final Pattern ADDRESS_PATTERN =
            Pattern.compile("^CAM(\\d{2})R(\\d{2})A(\\d{2})([ABC])$");

    /** Perfis de coleta conhecidos, na ordem em que foram definidos. */
    private final List<CollectionProfile> profiles;

    /**
     * Endereços ocupados no formato original ({@code CAMnnRnnAnnX}),
     * incluindo paletes de outros produtos, para a regra de movimentação
     * do atacado contar bloqueador de qualquer produto. Montados pelo
     * orquestrador a partir da planilha Pallet inteira.
     */
    private final Set<String> occupiedAddresses;

    /** ID do último palete visitado, para o varejo do modo ALWAYS. */
    private final String lastVisitedPalletId;

    /**
     * @param profiles perfis de coleta (CollectionProfile), na ordem de
     *                 prioridade — se mais de um casar, o primeiro vence;
     *                 {@code null} significa nenhum perfil
     * @param occupiedAddresses endereços ocupados no formato original
     *                          ({@code CAMnnRnnAnnX}), só posições com
     *                          palete com caixas, de qualquer produto;
     *                          {@code null} ou vazio significa sem ocupação
     *                          externa
     * @param lastVisitedPalletId ID do último palete visitado do produto,
     *                            para o varejo do modo {@code ALWAYS};
     *                            {@code null} quando ainda não houve coleta
     */
    public UserProfileStrategy(
            List<CollectionProfile> profiles,
            Set<String> occupiedAddresses,
            String lastVisitedPalletId
    ) {
        this.profiles = profiles == null ? List.of() : List.copyOf(profiles);
        this.occupiedAddresses = occupiedAddresses == null
                ? Set.of() : Set.copyOf(occupiedAddresses);
        this.lastVisitedPalletId = lastVisitedPalletId;
    }

    /**
     * Qual perfil casa com este pedido? É a pergunta que o orquestrador
     * faz para decidir o roteamento — a lógica de casamento mora aqui,
     * num lugar só.
     *
     * <p>Modo {@code ALWAYS}: casa se o produto do pedido tem perfil,
     * qualquer quantidade. Modo {@code TRIGGER_MATCHES}: casa se algum
     * gatilho casar com a condição do pedido E a quantidade for de
     * atacado pela regra do perfil ({@code profile.isWholesale}); gatilho
     * com quantidade de varejo não casa (segue para a ConditionStrategy).
     * Se mais de um perfil casar, devolve o primeiro da lista.</p>
     *
     * @param order pedido interpretado
     * @param requestedBoxes caixas pedidas, já convertidas do need em kg
     * @param stockBoxes caixas do produto em estoque (para a regra de
     *                   atacado percentual do perfil)
     * @return o perfil que casa, ou vazio se nenhum casar
     */
    public Optional<CollectionProfile> matchingProfile(
            InterpretedOrder order,
            int requestedBoxes,
            int stockBoxes
    ) {
        for (CollectionProfile profile : profiles) {
            if (!profile.matches(order)) {
                continue;
            }
            if (profile.getActivationMode()
                    == CollectionProfile.ActivationMode.ALWAYS) {
                // Condição do pedido tem prioridade sobre o modo sempre:
                // com expressão, quem coleta é a ConditionStrategy.
                if (order.getExpression() == null) {
                    return Optional.of(profile);
                }
                continue;
            }
            // TRIGGER_MATCHES: matches() já garantiu que algum gatilho
            // casou; falta a quantidade ser de atacado pela regra do perfil.
            if (profile.isWholesale(requestedBoxes, stockBoxes)) {
                return Optional.of(profile);
            }
        }
        return Optional.empty();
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
            // em caixas nem saber os Dias Prod das frações de validade.
            // Igual às irmãs: mapa sem paletes/caixas,
            // orderSatisfied=false e deficit=null.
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

        List<Pallet> loadedPallets = loadPallets(order, importPallet);
        int stockBoxes = 0;
        for (Pallet pallet : loadedPallets) {
            stockBoxes += Math.max(0, pallet.getExpectedBoxCount());
        }
        if (stockBoxes <= 0) {
            stockBoxes = productBoxes.size();
        }

        Optional<CollectionProfile> matched =
                matchingProfile(order, requestedBoxes, stockBoxes);
        if (matched.isEmpty()) {
            // O orquestrador só chama esta estratégia quando algum perfil
            // casa; sem casamento, não inventa coleta: mapa vazio, não
            // satisfeito, deficit em caixas.
            map.setPlannedBoxes(0);
            map.orderSatisfied();
            return map;
        }
        CollectionProfile profile = matched.get();
        boolean wholesale = profile.isWholesale(requestedBoxes, stockBoxes);

        if (profile.isSearchByPallet()) {
            collectByPallet(profile, wholesale, order, importPallet, importStockBox,
                    loadedPallets, requestedBoxes, productionDays, map);
        } else {
            collectByIndividualBoxes(profile, wholesale, productBoxes,
                    requestedBoxes, productionDays, map);
        }

        // O PickingMap compara caixas planejadas x caixas pedidas e o
        // deficit sai em quantidade de caixas.
        map.orderSatisfied();
        return map;
    }

    // ------------------------------------------------------------------
    // Busca por palete (ex.: frango 11046 — a condição PAC conta)
    // ------------------------------------------------------------------

    private void collectByPallet(
            CollectionProfile profile,
            boolean wholesale,
            InterpretedOrder order,
            ImportPallet importPallet,
            ImportStockBox importStockBox,
            List<Pallet> loadedPallets,
            int requestedBoxes,
            int productionDays,
            PickingMap map
    ) throws IOException {
        // Filtro PAC: condições PAC da expressão. Pedido PAC = 8 só pega
        // palete com 8 pacotes por caixa.
        List<Condition> pacConditions = pacConditions(order);
        List<Pallet> filtered = new ArrayList<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            if (!pacConditions.isEmpty()
                    && !palletMatchesPac(pallet, pacConditions, importStockBox)) {
                continue;
            }
            filtered.add(pallet);
        }

        if (wholesale) {
            collectWholesaleByPallet(profile, loadedPallets, filtered,
                    requestedBoxes, productionDays, map);
        } else {
            collectRetailByPallet(profile, importPallet, importStockBox,
                    pacConditions, filtered, requestedBoxes, productionDays, map);
        }
    }

    /**
     * Atacado por palete, com os números do perfil: validade mínima pela
     * fração de atacado, rua base (mais caixas elegíveis, empate menor
     * câmara/rua), plano rua base -> outras ruas pelo menos
     * streetChangePercent mais velhas que o mais velho da base -> demais,
     * movimentação máxima do perfil contando bloqueadores de qualquer
     * produto e parcial sendo o mais novo dos pegos. Mesma lógica da
     * WholesaleStrategy, com as regras vindas do perfil.
     */
    private void collectWholesaleByPallet(
            CollectionProfile profile,
            List<Pallet> loadedPallets,
            List<Pallet> filtered,
            int requestedBoxes,
            int productionDays,
            PickingMap map
    ) {
        long minimumDays = profile.wholesaleMinValidityDays(productionDays);

        List<Candidate> eligible = new ArrayList<>();
        for (Pallet pallet : filtered) {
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

        List<Candidate> planOrder = planOrder(profile, eligible);
        List<Candidate> selected = selectCandidates(profile, planOrder,
                occupiedPositions(loadedPallets),
                normalizeOccupiedAddresses(occupiedAddresses),
                requestedBoxes);
        applyWholesaleSelection(requestedBoxes, selected, map);
    }

    /**
     * Varejo por palete (só modo ALWAYS), com os números do perfil:
     * último palete primeiro, depois facilidade de acesso (Address.peso),
     * mais velho na mesma facilidade, empate menos caixas, validade
     * mínima pela fração de varejo do perfil e parcial sendo o último
     * onde a coleta parar. O filtro PAC também vale aqui — inclusive
     * para o último palete.
     */
    private void collectRetailByPallet(
            CollectionProfile profile,
            ImportPallet importPallet,
            ImportStockBox importStockBox,
            List<Condition> pacConditions,
            List<Pallet> filtered,
            int requestedBoxes,
            int productionDays,
            PickingMap map
    ) throws IOException {
        long minimumDays = profile.retailMinValidityDays(productionDays);

        Pallet lastVisited = loadLastVisitedPallet(importPallet);
        if (lastVisited != null && !pacConditions.isEmpty()
                && !palletMatchesPac(lastVisited, pacConditions, importStockBox)) {
            // Último palete de outro tamanho não serve para este pedido.
            lastVisited = null;
        }

        List<Pallet> candidates = new ArrayList<>();
        for (Pallet pallet : filtered) {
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
                .comparingInt((Pallet pallet) -> accessWeight(pallet))
                .thenComparingInt(Pallet::getDaysToExpire)
                .thenComparingInt(Pallet::getExpectedBoxCount));

        // Último palete primeiro (continuidade), sem reaplicar a validade
        // mínima: pela regra do Allan, ele nunca está abaixo do mínimo.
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
    // Busca por caixa individual (ex.: 5020 — ignora a condição)
    // ------------------------------------------------------------------

    /**
     * Coleta caixa a caixa, a mais velha primeiro, respeitando a fração
     * de validade do perfil (varejo ou atacado conforme a quantidade pela
     * regra do perfil). A condição do pedido é ignorada neste modo: quem
     * manda são as frações do perfil. Caixas coletáveis: disponíveis, com
     * endereço válido (não "SEM ENDEREÇO") e Dias a Vencer preenchido.
     * Não marca caixa como indisponível — só planeja.
     */
    private void collectByIndividualBoxes(
            CollectionProfile profile,
            boolean wholesale,
            List<StockBox> productBoxes,
            int requestedBoxes,
            int productionDays,
            PickingMap map
    ) {
        long minimumDays = wholesale
                ? profile.wholesaleMinValidityDays(productionDays)
                : profile.retailMinValidityDays(productionDays);

        List<StockBox> collectable = new ArrayList<>();
        for (StockBox box : productBoxes) {
            if (box == null || !box.isAvailable()) {
                continue;
            }
            if (!hasValidAddress(box)) {
                continue;
            }
            if (box.getDaysToExpire() == null
                    || box.getDaysToExpire() < minimumDays) {
                continue;
            }
            collectable.add(box);
        }
        // Mais velha primeiro; no empate, posição mais fácil.
        collectable.sort(Comparator
                .comparingInt(StockBox::getDaysToExpire)
                .thenComparingInt(UserProfileStrategy::accessWeight));

        int plannedBoxes = 0;
        for (StockBox box : collectable) {
            if (plannedBoxes >= requestedBoxes) {
                break;
            }
            map.getBoxes().add(box);
            plannedBoxes++;
        }
        map.setPlannedBoxes(plannedBoxes);
    }

    // ------------------------------------------------------------------
    // Filtro PAC
    // ------------------------------------------------------------------

    /** Condições PAC da expressão do pedido (vazia se não houver). */
    private List<Condition> pacConditions(InterpretedOrder order) {
        List<Condition> pac = new ArrayList<>();
        Expression expression = order.getExpression();
        if (expression == null || expression.getConditions() == null) {
            return pac;
        }
        for (Condition condition : expression.getConditions()) {
            if (condition != null && condition.getType() == ConditionType.PAC
                    && condition.getValue() instanceof Number) {
                pac.add(condition);
            }
        }
        return pac;
    }

    /**
     * O palete tem a quantidade de pacotes por caixa pedida nas condições
     * PAC? A classe Pallet não guarda pacotes, então o tamanho é derivado
     * das caixas do palete (packages da StockBox, via loadAllForPallet):
     * palete de frango não mistura tamanhos, então basta a primeira caixa
     * com packages preenchido. Palete sem caixa conhecida não prova o
     * tamanho e fica fora quando há filtro PAC.
     */
    private boolean palletMatchesPac(
            Pallet pallet,
            List<Condition> pacConditions,
            ImportStockBox importStockBox
    ) throws IOException {
        Integer packages = palletPackages(pallet, importStockBox);
        if (packages == null) {
            return false;
        }
        for (Condition condition : pacConditions) {
            int wanted = ((Number) condition.getValue()).intValue();
            boolean ok = switch (condition.getOperator()) {
                case EQUAL -> packages == wanted;
                case NOT_EQUAL -> packages != wanted;
                case GREATER_THAN -> packages > wanted;
                case LESS_THAN -> packages < wanted;
                case GREATER_OR_EQUAL -> packages >= wanted;
                case LESS_OR_EQUAL -> packages <= wanted;
            };
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private Integer palletPackages(Pallet pallet, ImportStockBox importStockBox)
            throws IOException {
        if (pallet.getBoxes() != null) {
            for (StockBox box : pallet.getBoxes()) {
                if (box != null && box.getPackages() != null) {
                    return box.getPackages();
                }
            }
        }
        if (importStockBox == null || pallet.getPalletID() == null) {
            return null;
        }
        List<StockBox> boxes = importStockBox.loadAllForPallet(pallet.getPalletID());
        if (boxes == null) {
            return null;
        }
        for (StockBox box : boxes) {
            if (box != null && box.getPackages() != null) {
                return box.getPackages();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Atacado por palete — plano, movimentação e parcial
    // (mesma lógica da WholesaleStrategy, números do perfil)
    // ------------------------------------------------------------------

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
     * câmara/rua), outras ruas pelo menos streetChangePercent do perfil
     * mais velhas que o mais velho da base e demais ruas. Dentro de cada
     * grupo, mais velho primeiro e, no empate, menos caixas.
     */
    private List<Candidate> planOrder(CollectionProfile profile,
                                      List<Candidate> eligible) {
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
        // Limite da troca de rua, do perfil: palete de outra rua só entra
        // no grupo prioritário se for pelo menos streetChangePercent mais
        // velho que o mais velho da rua base (16% -> 84% dos dias).
        long streetChangeLimit = Math.floorDiv(
                (100L - profile.getStreetChangePercent()) * baseOldestDays, 100L);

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
     * do perfil. Membros do plano inicial (prefixo até cobrir o pedido) e
     * paletes já selecionados não contam como bloqueadores. Custo maior
     * ou igual à movimentação máxima descarta o candidato por enquanto;
     * descartados são retestados após cada coleta confirmada. Se nenhum
     * restante passar, o restante cai para a ordem PADRÃO (facilidade,
     * mais velho, menos caixas).
     */
    private List<Candidate> selectCandidates(
            CollectionProfile profile,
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
                if (cost >= profile.getMaxMovement()) {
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
     * (conversão kg -> caixas e Dias Prod) e, no modo caixa individual,
     * para a própria coleta.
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
        List<Pallet> pallets = importPallet.palletLoadAll(order.etiquetteCode);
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
     * Último palete visitado, para o varejo do modo ALWAYS. Se o ID for
     * nulo, o palete não existir ou não tiver caixas, retorna {@code null}
     * e a coleta segue direto pelas regras de varejo do perfil.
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
     *  e endereço parseável, mesmo abaixo da validade mínima — bloqueiam
     *  a rua do mesmo jeito. */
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

    private boolean hasValidAddress(StockBox box) {
        return box.getAddress() != null
                && isValidOriginal(box.getAddress().getOriginal());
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

    private static int accessWeight(StockBox box) {
        if (box.getAddress() != null && box.getAddress().getPeso() != null) {
            return box.getAddress().getPeso();
        }
        return Integer.MAX_VALUE;
    }

    private static Set<Pallet> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }
}
