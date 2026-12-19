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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Estratégia PADRÃO para pedidos de varejo (sem condition), no modelo por
 * quantidade de caixas.
 * <p>
 * A necessidade do pedido chega em kg e é convertida uma única vez para
 * caixas pedidas, usando o peso líquido de uma caixa de referência do
 * produto: {@code caixasPedidas = round(need / pesoCaixaReferencia)}.
 * Depois da conversão, esta estratégia só enxerga palete — nunca as caixas
 * do palete. Quem coleta caixas específicas é a ConditionStrategy.
 * <p>
 * Dados usados de cada palete, todos em nível de palete:
 * {@code expectedBoxCount} (quantidade de caixas), {@code daysToExpire}
 * (Dias a Vencer da planilha Pallet) e o peso de acesso do endereço
 * (facilidade). As caixas dos paletes não são carregadas e
 * {@code map.boxes} fica vazio; o deficit do mapa é em caixas.
 * <p>
 * Ordenação PADRÃO: facilidade de acesso primeiro (menor peso), dentro da
 * mesma facilidade o palete mais velho (menor Dias a Vencer) e, no empate,
 * o palete com menos caixas. Facilidade sempre vence: esgota o palete mais
 * fácil antes de ir para o próximo. O palete parcial é simplesmente o
 * último onde a coleta parar.
 * <p>
 * Esta estratégia apenas planeja a coleta e monta o {@link PickingMap},
 * sem marcar caixas nem alterar o estoque. A baixa é responsabilidade de
 * outra parte do sistema, depois da confirmação do mapa. Também não lê o
 * condition do pedido: pedido que chega aqui é de varejo.
 */
public class StandardStrategy implements PickingStrategy {

    /** Regras de picking, carregadas do picking-config.json. Obrigatória:
     *  nenhum número de regra vive embutido nesta classe. */
    private final PickingConfig config;

    private final String lastVisitedPalletId;

    /**
     * @param config configuração das regras (PickingConfig), carregada do
     *               arquivo — não pode ser null; sem config a estratégia
     *               nem é criada
     * @param lastVisitedPalletId ID do último palete visitado para o produto;
     *                            {@code null} quando ainda não houve coleta
     */
    public StandardStrategy(PickingConfig config, String lastVisitedPalletId) {
        this.config = Objects.requireNonNull(config,
                "PickingConfig é obrigatória — carregar do picking-config.json");
        this.lastVisitedPalletId = lastVisitedPalletId;
    }

    /**
     * Sem último palete visitado (primeira coleta do produto).
     * Equivale a {@code StandardStrategy(config, null)}.
     */
    public StandardStrategy(PickingConfig config) {
        this(config, null);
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
            // Retorna o mapa sem paletes: orderSatisfied=false e
            // deficit=null (não é falta de estoque, é falta de referência).
            map.setRequestedBoxes(null);
            map.orderSatisfied();
            return map;
        }

        int requestedBoxes = Math.max(1,
                (int) Math.round(order.getNeed() / referenceBox.getNetWeight()));
        long productionDays = ChronoUnit.DAYS.between(
                referenceBox.getProductionDate(),
                referenceBox.getExpirationDate());
        // Validade mínima de varejo, da PickingConfig (1/3 dos Dias Prod
        // com a config atual). Dias Prod é no máximo 365, cabe em int.
        long minimumDays = config.retailMinValidityDays((int) productionDays);

        map.setRequestedBoxes(requestedBoxes);

        Pallet lastVisited = loadLastVisitedPallet(importPallet);
        List<Pallet> candidates = eligiblePallets(
                order, importPallet, minimumDays, lastVisited);

        // Regra PADRÃO: facilidade primeiro; dentro da mesma facilidade, o
        // mais velho; no empate, o palete com menos caixas.
        candidates.sort(Comparator
                .comparingInt(StandardStrategy::accessWeight)
                .thenComparingInt(Pallet::getDaysToExpire)
                .thenComparingInt(Pallet::getExpectedBoxCount));

        // INTERPRETAÇÃO A CONFIRMAR: o último palete visitado continua
        // sendo pego primeiro (continuidade da coleta anterior), e a
        // facilidade vence dentro da seleção PADRÃO. Se a facilidade
        // também passar na frente do último palete, basta não colocá-lo
        // na frente da fila aqui.
        List<Pallet> collectionOrder = new ArrayList<>();
        if (lastVisited != null) {
            collectionOrder.add(lastVisited);
        }
        collectionOrder.addAll(candidates);

        collect(requestedBoxes, collectionOrder, map);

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
     * Carrega o último palete visitado. Não reaplica o filtro de validade
     * mínima: pela regra do Allan, o último palete nunca está abaixo do
     * mínimo. Se o ID for nulo, o palete não existir ou não tiver caixas,
     * retorna {@code null} e a coleta segue direto pela regra PADRÃO.
     */
    private Pallet loadLastVisitedPallet(ImportPallet importPallet) throws IOException {
        if (lastVisitedPalletId == null || importPallet == null) {
            return null;
        }
        Pallet pallet = importPallet.LoadPallet(lastVisitedPalletId);
        if (pallet == null || pallet.getExpectedBoxCount() <= 0) {
            return null;
        }
        return pallet;
    }

    /**
     * Carrega os paletes do produto (chave Sankhya) e filtra em nível de
     * palete: endereço válido, quantidade de caixas positiva e validade
     * mínima de varejo (Dias a Vencer do palete >= mínimo da PickingConfig).
     * O último palete visitado sai da lista para não ser pego duas vezes.
     */
    private List<Pallet> eligiblePallets(
            InterpretedOrder order,
            ImportPallet importPallet,
            long minimumDays,
            Pallet lastVisited
    ) throws IOException {
        List<Pallet> eligible = new ArrayList<>();
        if (importPallet == null) {
            return eligible;
        }
        List<Pallet> pallets = importPallet.palletLoadAll(order.etiquetteCode);
        if (pallets == null) {
            return eligible;
        }

        Set<String> seenIds = new HashSet<>();
        for (Pallet pallet : pallets) {
            if (pallet == null) {
                continue;
            }
            if (lastVisited != null
                    && lastVisitedPalletId.equals(pallet.getPalletID())) {
                continue;
            }
            if (pallet.getPalletID() != null && !seenIds.add(pallet.getPalletID())) {
                continue;
            }
            if (pallet.getExpectedBoxCount() <= 0) {
                continue;
            }
            if (!hasValidAddress(pallet)) {
                continue;
            }
            if (pallet.getDaysToExpire() < minimumDays) {
                continue;
            }
            eligible.add(pallet);
        }
        return eligible;
    }

    private boolean hasValidAddress(Pallet pallet) {
        if (pallet.getAddress() == null
                || pallet.getAddress().getOriginal() == null
                || pallet.getAddress().getOriginal().isBlank()) {
            return false;
        }
        String original = pallet.getAddress().getOriginal().toUpperCase(Locale.ROOT);
        return !original.contains("SEM ENDEREÇO")
                && !original.contains("SEM ENDERECO");
    }

    private static int accessWeight(Pallet pallet) {
        if (pallet.getAddress() != null && pallet.getAddress().getPeso() != null) {
            return pallet.getAddress().getPeso();
        }
        return Integer.MAX_VALUE;
    }

    /**
     * Coleta por palete inteiro, na ordem recebida, até somar as caixas
     * pedidas. O parcial é o último palete onde a coleta parar, com
     * {@code quantityToRemove} igual às caixas que ainda faltam dele. Se o
     * último palete for pego inteiro exatamente, não há parcial. Se o
     * estoque elegível não cobrir o pedido, todos entram inteiros, sem
     * parcial, e o deficit (em caixas) fica para o PickingMap calcular.
     */
    private void collect(int requestedBoxes, List<Pallet> collectionOrder, PickingMap map) {
        int remainingBoxes = requestedBoxes;

        for (Pallet pallet : collectionOrder) {
            if (remainingBoxes <= 0) {
                break;
            }
            int boxesTaken = Math.min(pallet.getExpectedBoxCount(), remainingBoxes);
            map.getPallets().add(pallet);
            remainingBoxes -= boxesTaken;

            if (boxesTaken < pallet.getExpectedBoxCount()) {
                map.setPalletToRemoveBoxes(pallet);
                map.setQuantityToRemove(boxesTaken);
            }
        }
    }
}
