package com.allancleitonppma.sscagent.application.pickingStrategies;


import com.allancleitonppma.sscagent.application.model.PickingConfig;
import com.allancleitonppma.sscagent.application.usecase.ImportPallet;
import com.allancleitonppma.sscagent.application.usecase.ImportStockBox;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;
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
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Estratégia de atacado, no mesmo modelo por quantidade de caixas da
 * {@link StandardStrategy}.
 *
 * <p>A classificação do pedido como atacado é responsabilidade da classe
 * orquestradora, fora desta estratégia. Também não há último palete no
 * atacado: ele é ignorado.</p>
 *
 * <p>A necessidade chega em kg e é convertida uma única vez para caixas
 * pedidas usando o peso líquido de uma caixa de referência do produto:
 * {@code caixasPedidas = round(need / pesoCaixaReferencia)}. Depois da
 * conversão, a estratégia só enxerga palete — nunca as caixas do palete.
 * Os dados usados são {@code expectedBoxCount}, {@code daysToExpire} e o
 * endereço original do palete. {@code map.boxes} fica vazio e o deficit do
 * mapa é em quantidade de caixas.</p>
 *
 * <p>Regras de seleção:</p>
 * <ol>
 *   <li>Validade mínima de atacado: Dias a Vencer do palete maior ou igual
 *       ao mínimo da PickingConfig (2/3 dos Dias Prod com a config atual).
 *       Os Dias Prod vêm da caixa de referência (fabricação até validade).</li>
 *   <li>Rua e posição são extraídas de {@code address.original}, no formato
 *       {@code CAMnnRnnAnnX} (ex.: {@code CAM02R11A03C} = câmara 02, rua 11,
 *       nível 3, profundidade C). Palete com endereço fora desse formato
 *       fica fora da seleção, porque não dá para aplicar as regras de rua
 *       e movimentação com segurança.</li>
 *   <li>Rua base é a rua com mais caixas elegíveis do produto; no empate,
 *       a menor câmara/rua. Esta definição da rua base é a interpretação
 *       vinda do módulo Java.</li>
 *   <li>O plano prioriza: paletes da rua base; depois paletes de outras
 *       ruas pelo menos {@code streetChangePercent} mais velhos que o mais
 *       velho da rua base (16% com a config atual, ou seja,
 *       {@code daysToExpire <= floor(0,84 * diasMaisVelhoBase)}); depois
 *       os demais. Dentro de cada grupo, mais velho primeiro e, no empate,
 *       menos caixas. O plano inicial é o prefixo dessa ordem até cobrir
 *       as caixas pedidas.</li>
 *   <li>Regra de movimentação (regra dos 7 com a config atual): antes de
 *       confirmar um palete, conta quantos paletes ocupam as posições
 *       bloqueadoras da mesma rua. Para alvo {@code NA},
 *       nenhuma; {@code NB}, posições {@code 1A..NA}; {@code NC}, posições
 *       {@code 1A..NA} e {@code 1B..NB}. Não contam paletes já selecionados
 *       nem membros do plano inicial. Custo maior ou igual a
 *       {@code maxMovement} descarta o candidato por enquanto; descartados
 *       são retestados após cada coleta confirmada, porque bloqueadores
 *       selecionados saem da rua. Se nenhum candidato restante passar, o
 *       restante cai para a ordem PADRÃO (facilidade, mais velho, menos
 *       caixas), interpretação vinda do módulo Java.</li>
 *   <li>O palete parcial é o mais novo entre os pegos: os demais entram
 *       inteiros e o mais novo fornece só as caixas que faltam. Se os
 *       demais já cobrirem o pedido sem o mais novo, ele sai da seleção e
 *       a verificação se repete. No empate de idade do mais novo, vale o
 *       último na ordem do plano.</li>
 * </ol>
 *
 * <p><b>Requisito da regra de movimentação:</b> bloqueador conta independente do
 * produto. Como esta estratégia só carrega paletes do produto, pela chave
 * Sankhya, a ocupação completa da rua vem de fora, pelo construtor: o
 * conjunto de endereços ocupados ({@code CAMnnRnnAnnX}, só posições com
 * palete com caixas), montado pela orquestradora a partir da planilha
 * Pallet inteira. Sem essa ocupação, a contagem fica subestimada e só
 * enxerga os paletes do produto carregados. Dentro desses, um palete
 * abaixo da validade mínima continua contando como bloqueador se estiver
 * fisicamente na posição, porque ele precisa ser movimentado do mesmo
 * jeito.</p>
 *
 * <p>Esta estratégia apenas planeja a coleta e monta o {@link PickingMap},
 * sem marcar caixas nem alterar o estoque. Também não lê o condition do
 * pedido.</p>
 */
public class WholesaleStrategy implements PickingStrategy {

    private static final Pattern ADDRESS_PATTERN =
            Pattern.compile("^CAM(\\d{2})R(\\d{2})A(\\d{2})([ABC])$");

    /**
     * Endereços ocupados no formato original ({@code CAMnnRnnAnnX}),
     * incluindo paletes de outros produtos. É a ocupação física completa
     * conhecida pela orquestradora; sem ela, a regra dos 7 só enxerga os
     * paletes do produto carregados pela estratégia.
     */
    private final Set<String> occupiedAddresses;

    /** Regras de picking, carregadas do picking-config.json. Obrigatória:
     *  nenhum número de regra vive embutido nesta classe. */
    private final PickingConfig config;

    /**
     * @param config configuração das regras (PickingConfig), carregada do
     *               arquivo — não pode ser null; sem config a estratégia
     *               nem é criada
     * @param occupiedAddresses endereços ocupados no formato original
     *                          ({@code CAMnnRnnAnnX}), só posições com
     *                          palete com caixas (Total Caixas &gt; 0),
     *                          montados pela orquestradora a partir da
     *                          planilha Pallet inteira; {@code null} ou
     *                          vazio significa sem ocupação externa
     */
    public WholesaleStrategy(PickingConfig config, Set<String> occupiedAddresses) {
        this.config = Objects.requireNonNull(config,
                "PickingConfig é obrigatória — carregar do picking-config.json");
        this.occupiedAddresses = normalizeOccupiedAddresses(occupiedAddresses);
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
            map.orderSatisfied();
            return map;
        }

        StockBox referenceBox = loadReferenceBox(order, importStockBox);
        if (referenceBox == null) {
            // Sem caixa de referência válida não dá para converter o need
            // em caixas nem saber os Dias Prod do mínimo de validade.
            // Igual à StandardStrategy: mapa sem paletes,
            // orderSatisfied=false e deficit=null.
            map.setRequestedBoxes(null);
            map.orderSatisfied();
            return map;
        }

        int requestedBoxes = Math.max(1,
                (int) Math.round(order.getNeed() / referenceBox.getNetWeight()));
        long productionDays = ChronoUnit.DAYS.between(
                referenceBox.getProductionDate(),
                referenceBox.getExpirationDate());
        // Validade mínima de atacado, da PickingConfig (2/3 dos Dias Prod
        // com a config atual). Dias Prod é no máximo 365, cabe em int.
        long minimumDays = config.wholesaleMinValidityDays((int) productionDays);

        map.setRequestedBoxes(requestedBoxes);

        List<Pallet> loadedPallets = loadPallets(order, importPallet);
        Set<PositionKey> productOccupiedPositions = occupiedPositions(loadedPallets);
        List<Candidate> eligible = eligibleCandidates(loadedPallets, minimumDays);

        if (!eligible.isEmpty()) {
            List<Candidate> planOrder = planOrder(eligible);
            List<Candidate> selected = select(
                    requestedBoxes, planOrder, productOccupiedPositions);
            applySelection(requestedBoxes, selected, map);
        }

        // O PickingMap compara caixas planejadas x caixas pedidas e o
        // deficit sai em quantidade de caixas.
        map.orderSatisfied();
        return map;
    }

    /**
     * Busca a caixa de referência do produto (chave Sankhya): a primeira
     * caixa com peso líquido positivo e datas de fabricação/validade
     * preenchidas. Ela serve só para a conversão kg -> caixas e para os
     * Dias Prod do mínimo de validade; não é uma caixa a coletar.
     */
    private StockBox loadReferenceBox(
            InterpretedOrder order,
            ImportStockBox importStockBox
    ) throws IOException {
        if (importStockBox == null) {
            return null;
        }
        List<StockBox> boxes = importStockBox.StockBoxLoadAll(order.getProduct());
        if (boxes == null) {
            return null;
        }
        for (StockBox box : boxes) {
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
     * Carrega os paletes do produto (chave Sankhya), removendo duplicados
     * pelo ID quando ele existe. A mesma lista alimenta a seleção e a
     * ocupação física conhecida da rua para a regra dos 7.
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
     * Posições ocupadas pelos paletes do produto carregados, com caixas e
     * endereço parseável, mesmo que estejam abaixo da validade mínima.
     * Eles podem não ser candidatos à coleta, mas bloqueiam a rua do mesmo
     * jeito. A ocupação de outros produtos vem pelo construtor.
     */
    private Set<PositionKey> occupiedPositions(List<Pallet> loadedPallets) {
        Set<PositionKey> occupied = new HashSet<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            ParsedAddress address = parseAddress(pallet);
            if (address != null) {
                occupied.add(address.positionKey());
            }
        }
        return occupied;
    }

    /**
     * Filtra os candidatos em nível de palete: endereço válido e parseável,
     * quantidade de caixas positiva e validade mínima de atacado
     * (Dias a Vencer >= mínimo da PickingConfig).
     */
    private List<Candidate> eligibleCandidates(
            List<Pallet> loadedPallets,
            long minimumDays
    ) {
        List<Candidate> eligible = new ArrayList<>();
        for (Pallet pallet : loadedPallets) {
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            if (pallet.getDaysToExpire() < minimumDays) {
                continue;
            }
            ParsedAddress address = parseAddress(pallet);
            if (address == null) {
                continue;
            }
            eligible.add(new Candidate(pallet, address));
        }
        return eligible;
    }

    /**
     * Monta a ordem do plano: rua base, outras ruas streetChangePercent mais
     * velhas que o mais velho da base e demais ruas. Dentro de cada grupo,
     * mais velho primeiro; no empate, menos caixas; depois endereço/ID só
     * para a ordem ficar determinística.
     */
    private List<Candidate> planOrder(List<Candidate> eligible) {
        Map<StreetKey, Integer> boxesByStreet = new HashMap<>();
        for (Candidate candidate : eligible) {
            boxesByStreet.merge(candidate.address.streetKey(),
                    candidate.pallet.getExpectedBoxCount(), Integer::sum);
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
                baseOldestDays = Math.min(
                        baseOldestDays, candidate.pallet.getDaysToExpire());
            }
        }
        // Limite da troca de rua, da PickingConfig: palete de outra rua só
        // entra se for pelo menos streetChangePercent mais velho que o mais
        // velho da rua base (16% com a config atual -> 84% dos dias).
        long sixteenPercentLimit = Math.floorDiv(
                (100L - config.getStreetChangePercent()) * baseOldestDays, 100L);

        List<Candidate> base = new ArrayList<>();
        List<Candidate> sixteenPercentOlder = new ArrayList<>();
        List<Candidate> others = new ArrayList<>();
        for (Candidate candidate : eligible) {
            if (candidate.address.streetKey().equals(baseStreet)) {
                base.add(candidate);
            } else if (candidate.pallet.getDaysToExpire() <= sixteenPercentLimit) {
                sixteenPercentOlder.add(candidate);
            } else {
                others.add(candidate);
            }
        }

        Comparator<Candidate> oldestFirst = Comparator
                .comparingInt((Candidate candidate) -> candidate.pallet.getDaysToExpire())
                .thenComparingInt(candidate -> candidate.pallet.getExpectedBoxCount())
                .thenComparing(candidate -> candidate.address.original())
                .thenComparing(candidate -> candidate.pallet.getPalletID(),
                        Comparator.nullsLast(String::compareTo));
        base.sort(oldestFirst);
        sixteenPercentOlder.sort(oldestFirst);
        others.sort(oldestFirst);

        List<Candidate> planOrder = new ArrayList<>(eligible.size());
        planOrder.addAll(base);
        planOrder.addAll(sixteenPercentOlder);
        planOrder.addAll(others);
        for (int i = 0; i < planOrder.size(); i++) {
            planOrder.get(i).planIndex = i;
        }
        return planOrder;
    }

    /**
     * Seleciona paletes inteiros seguindo o plano e a regra dos 7.
     *
     * <p>O plano inicial é o prefixo da ordem do plano até cobrir as
     * caixas pedidas; membros dele não contam como bloqueadores. A
     * varredura sempre recomeça do início após uma coleta confirmada, para
     * retestar descartados cujo custo pode ter caído. Se nenhum candidato
     * restante passar na regra dos 7, o restante é preenchido pela ordem
     * PADRÃO entre os elegíveis que sobraram.</p>
     */
    private List<Candidate> select(
            int requestedBoxes,
            List<Candidate> planOrder,
            Set<PositionKey> productOccupiedPositions
    ) {
        // Endereços que não contam como bloqueadores: membros do plano
        // inicial e, conforme a coleta avança, paletes já selecionados.
        Set<String> excludedAddresses = new HashSet<>();
        int plannedBoxes = 0;
        for (Candidate candidate : planOrder) {
            if (plannedBoxes >= requestedBoxes) {
                break;
            }
            excludedAddresses.add(candidate.address.original());
            plannedBoxes += candidate.pallet.getExpectedBoxCount();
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
                int cost = movementCost(
                        candidate, productOccupiedPositions, excludedAddresses);
                // Regra de movimentação, da PickingConfig (menos que
                // maxMovement, 7 com a config atual): custo maior ou igual
                // descarta o palete e testa o próximo.
                if (cost >= config.getMaxMovement()) {
                    continue;
                }
                selected.add(candidate);
                selectedPallets.add(candidate.pallet);
                excludedAddresses.add(candidate.address.original());
                selectedBoxes += candidate.pallet.getExpectedBoxCount();
                progressed = true;
                break; // recomeça: retesta descartados após esta coleta
            }
            if (!progressed) {
                break;
            }
        }

        if (selectedBoxes < requestedBoxes) {
            // Nenhum candidato restante passou na regra dos 7 (ou o estoque
            // elegível acabou): preenche o restante pela ordem PADRÃO.
            List<Candidate> remaining = new ArrayList<>();
            for (Candidate candidate : planOrder) {
                if (!selectedPallets.contains(candidate.pallet)) {
                    remaining.add(candidate);
                }
            }
            remaining.sort(Comparator
                    .comparingInt((Candidate candidate) -> accessWeight(candidate.pallet))
                    .thenComparingInt(candidate -> candidate.pallet.getDaysToExpire())
                    .thenComparingInt(candidate -> candidate.pallet.getExpectedBoxCount())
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
                selectedBoxes += candidate.pallet.getExpectedBoxCount();
            }
        }

        return selected;
    }

    /**
     * Custo de movimentação do candidato: quantas posições bloqueadoras da
     * mesma rua estão ocupadas, seja pela ocupação completa passada no
     * construtor (qualquer produto), seja por paletes do produto
     * carregados ainda na rua. Endereços de membros do plano inicial e de
     * paletes já selecionados saem da conta, e a posição do próprio alvo
     * nunca é bloqueadora dela mesma.
     */
    private int movementCost(
            Candidate candidate,
            Set<PositionKey> productOccupiedPositions,
            Set<String> excludedAddresses
    ) {
        Set<PositionKey> blockers = blockerPositions(candidate.address);
        if (blockers.isEmpty()) {
            return 0;
        }

        int cost = 0;
        for (PositionKey blocker : blockers) {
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
     * Normaliza a ocupação externa para o formato original canônico
     * ({@code CAMnnRnnAnnX}), ignorando nulos, vazios e endereços fora do
     * formato.
     */
    private static Set<String> normalizeOccupiedAddresses(
            Set<String> occupiedAddresses
    ) {
        Set<String> normalized = new HashSet<>();
        if (occupiedAddresses == null) {
            return normalized;
        }
        for (String address : occupiedAddresses) {
            if (address == null || address.isBlank()) {
                continue;
            }
            String candidate = address.trim().toUpperCase(Locale.ROOT);
            Matcher matcher = ADDRESS_PATTERN.matcher(candidate);
            if (matcher.matches()
                    && Integer.parseInt(matcher.group(3)) > 0) {
                normalized.add(candidate);
            }
        }
        return normalized;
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
     * entre os pegos. Se os demais paletes já cobrirem o pedido sem o
     * mais novo, ele sai da seleção e a verificação se repete. Estoque
     * insuficiente: todos inteiros, sem parcial, deficit em caixas.
     */
    private void applySelection(
            int requestedBoxes,
            List<Candidate> selected,
            PickingMap map
    ) {
        List<Candidate> working = new ArrayList<>(selected);
        int totalBoxes = 0;
        for (Candidate candidate : working) {
            totalBoxes += candidate.pallet.getExpectedBoxCount();
        }

        Candidate partial = null;
        int quantityToRemove = 0;

        while (totalBoxes > requestedBoxes && !working.isEmpty()) {
            Candidate newest = newestOf(working);
            int othersBoxes = totalBoxes - newest.pallet.getExpectedBoxCount();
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
        }
    }

    /**
     * Palete mais novo entre os pegos (maior Dias a Vencer). No empate de
     * idade, o último na ordem do plano.
     */
    private Candidate newestOf(List<Candidate> candidates) {
        Candidate newest = null;
        for (Candidate candidate : candidates) {
            if (newest == null
                    || candidate.pallet.getDaysToExpire()
                    > newest.pallet.getDaysToExpire()
                    || (candidate.pallet.getDaysToExpire()
                    == newest.pallet.getDaysToExpire()
                    && candidate.planIndex > newest.planIndex)) {
                newest = candidate;
            }
        }
        return newest;
    }

    /**
     * Extrai câmara, rua, nível e profundidade de
     * {@code address.original} no formato {@code CAMnnRnnAnnX}. Retorna
     * {@code null} para endereço ausente, "SEM ENDEREÇO" ou fora do
     * formato.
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

    private static int accessWeight(Pallet pallet) {
        if (pallet.getAddress() != null && pallet.getAddress().getPeso() != null) {
            return pallet.getAddress().getPeso();
        }
        return Integer.MAX_VALUE;
    }

    private static Set<Pallet> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    private record StreetKey(int chamber, int street) {
    }

    private record PositionKey(StreetKey streetKey, int level, char depth) {
        String original() {
            return String.format(Locale.ROOT, "CAM%02dR%02dA%02d%c",
                    streetKey.chamber(), streetKey.street(), level, depth);
        }
    }

    private record ParsedAddress(
            String original,
            int chamber,
            int street,
            int level,
            char depth
    ) {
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

        private Candidate(Pallet pallet, ParsedAddress address) {
            this.pallet = pallet;
            this.address = address;
        }
    }
}
