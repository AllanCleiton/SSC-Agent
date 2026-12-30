package com.allancleitonppma.sscagent.application.usecase;

import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.ItemOrder;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.Order;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.SalesLoad;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Consolidação da carga de vendas para a tela de análise, com
 * agrupamento MÁXIMO (desenho do Allan, 20/12/2026):
 *
 * <ul>
 *   <li><b>Condição igual junta tudo</b> — mesmo produto e mesma
 *   condição viram uma linha só, juntando sequências e clientes
 *   diferentes, inclusive cliente com regra que ganhou condição
 *   (a condição posta na tela manda mais que a regra).</li>
 *   <li><b>Instrução sem condição agrupa pelo texto</b> — é a linha
 *   que o Allan avalia para inserir ou não uma condição; mesmo
 *   produto e mesmo texto de instrução juntam independentemente de
 *   pedido, sequência ou cliente (inclusive cliente com regra).
 *   Texto diferente fica em linha diferente.</li>
 *   <li><b>Cliente com regra sem condição separa</b> — linha própria
 *   por cliente com regra (sequências do mesmo cliente juntam),
 *   para a regra de coleta dele valer.</li>
 *   <li><b>O resto agrupa</b> — pedido comum, sem condição, sem
 *   instrução e sem regra, junta por produto.</li>
 * </ul>
 *
 * <p>As origens de cada linha agrupada ficam guardadas na lista de
 * identidades (sequência + cliente) do {@link OrderPreview}: é ela
 * que alimenta a coluna Sequência(s) da tabela e o cabeçalho do
 * bloco especial. Os campos singulares {@code customerId}/
 * {@code sequence} só ficam preenchidos quando a linha é de um
 * cliente/uma sequência só.</p>
 */
public class ConsolidateSalesLoad {

    static List<OrderPreview> previews = new ArrayList<>();

    private static void preConsolidat(Path path, ImportSalesLoadUseCase ImportSalesLoad) throws IOException {

        SalesLoad salesLoad = ImportSalesLoad.execute(path);

        for (Order order : salesLoad.Orders) {

            for (ItemOrder itemOrder : order.lines) {

                OrderPreview orderPreview = new OrderPreview();

                orderPreview.setOrder(String.valueOf(order.orderId));

                orderPreview.setInstruction(String.valueOf(order.loadingInstruction));

                orderPreview.setProduct(String.valueOf(itemOrder.productCode));

                // Cod. Etiq. em branco = igual ao código fiscal.
                orderPreview.setEtiquetteCode(
                        itemOrder.etiquetteCode == null
                                || itemOrder.etiquetteCode.isBlank()
                                ? String.valueOf(itemOrder.productCode)
                                : itemOrder.etiquetteCode);

                orderPreview.setNeed(itemOrder.quantity);

                orderPreview.setCondition(String.valueOf(itemOrder.condition));

                orderPreview.setCustomerId(order.customerId);

                orderPreview.setSequence(order.sequence);

                orderPreview.setIdentities(List.of(
                        new OrderIdentity(order.sequence, order.customerId)));

                previews.add(orderPreview);

            }

        }

    }

    /**
     * Consolidação sem separação por cliente: ninguém tem regra.
     */
    public static List<OrderPreview> consolidate(Path path, ImportSalesLoadUseCase salesLoadUseCase, List<OrderPreview> ordes) throws IOException {
        return consolidate(path, salesLoadUseCase, ordes, Map.of());
    }

    /**
     * Consolida com agrupamento máximo: condição igual junta;
     * sem condição, instrução igual junta pelo texto; cliente com
     * regra só separa quando não tem condição nem instrução.
     *
     * @param customerGroups ids dos clientes que têm
     *                            {@code ClientCondition}; {@code null}
     *                            ou vazio = ninguém separa por cliente
     */
    public static List<OrderPreview> consolidate(Path path, ImportSalesLoadUseCase salesLoadUseCase, List<OrderPreview> ordes, Map<Long, String> customerGroups) throws IOException {

        if (salesLoadUseCase == null && !(ordes.isEmpty())) {

            previews.clear();

            previews.addAll(ordes);

        } else if (salesLoadUseCase != null) {

            preConsolidat(path, salesLoadUseCase);

        }

        Map<Long, String> grupos = customerGroups == null ? Map.of() : customerGroups;

        Map<ConsolidationKey, OrderPreview> consolidated = new LinkedHashMap<>();

        for (OrderPreview preview : previews) {

            ConsolidationKey key = keyOf(preview, grupos);

            OrderPreview result = consolidated.get(key);

            if (result == null) {

                result = new OrderPreview(

                        UUID.randomUUID(),

                        preview.getProduct(),

                        preview.getNeed(),

                        preview.getCondition(),

                        preview.getOrder(),

                        preview.getInstruction()

                );

                result.setEtiquetteCode(preview.getEtiquetteCode());

                result.setIdentities(new ArrayList<>(identidadesDe(preview)));

                if (!result.getConsolidateOrders().contains(preview.getOrder())) {

                    result.getConsolidateOrders().add(preview.getOrder());

                }

                consolidated.put(key, result);

            } else {

                result.setNeed(

                        result.getNeed() + preview.getNeed()

                );

                for (OrderIdentity identity : identidadesDe(preview)) {

                    if (!result.getIdentities().contains(identity)) {

                        result.getIdentities().add(identity);

                    }

                }

                if (!result.getConsolidateOrders()

                        .contains(preview.getOrder())) {

                    result.getConsolidateOrders()

                            .add(preview.getOrder());

                }

            }

        }

        // Campos singulares derivados das identidades: customerId só
        // fica preenchido se o grupo for de um cliente só; sequence
        // só se for de uma sequência só. Grupo misturado fica null
        // nos singulares, mas mantém todas as identidades (coluna
        // Sequência(s) e cabeçalho do bloco especial leem a lista).
        for (OrderPreview result : consolidated.values()) {

            List<Long> customers = new ArrayList<>();
            List<Integer> sequences = new ArrayList<>();

            for (OrderIdentity identity : result.getIdentities()) {

                if (identity.customerId() != null
                        && !customers.contains(identity.customerId())) {
                    customers.add(identity.customerId());
                }

                if (identity.sequence() != null
                        && !sequences.contains(identity.sequence())) {
                    sequences.add(identity.sequence());
                }

            }

            boolean mesmoGrupo = !customers.isEmpty()
                    && customers.stream()
                    .map(grupos::get)
                    .distinct()
                    .count() == 1
                    && grupos.containsKey(customers.get(0));

            result.setCustomerId(customers.size() == 1 || mesmoGrupo
                    ? customers.get(0) : null);

            result.setSequence(sequences.size() == 1 ? sequences.get(0) : null);

        }

        previews.clear();

        return consolidated.values().stream().toList();

    }

    /**
     * Chave de agrupamento, na ordem de precedência do desenho:
     * condição manda (junta tudo, inclusive cliente com regra e
     * instruções diferentes); sem condição, o texto da instrução
     * agrupa para avaliação, independentemente de pedido,
     * sequência ou cliente; sem condição e sem instrução, cliente
     * com regra separa por cliente; o resto agrupa por produto.
     */
    private static ConsolidationKey keyOf(OrderPreview preview, Map<Long, String> grupos) {

        String condition = meaningful(preview.getCondition());

        if (condition != null) {
            return new ConsolidationKey(
                    preview.getProduct(), preview.getEtiquetteCode(),
                    condition, null, null);
        }

        String instruction = meaningful(preview.getInstruction());

        if (instruction != null) {
            // Linha de avaliação agrupada pelo texto: pedido,
            // sequência e cliente não separam — inclusive cliente
            // com regra com a mesma instrução entra no grupo.
            return new ConsolidationKey(
                    preview.getProduct(), preview.getEtiquetteCode(),
                    null, instruction, null);
        }

        String  clienteComRegra = clienteComRegraDe(preview, grupos);

        if (clienteComRegra != null) {
            return new ConsolidationKey(
                    preview.getProduct(), preview.getEtiquetteCode(),
                    null, null, clienteComRegra);
        }

        return new ConsolidationKey(
                preview.getProduct(), preview.getEtiquetteCode(),
                null, null, null);

    }

    /**
     * Cliente com regra da linha, quando ela é de um cliente só com
     * regra. Linha já agrupada de vários clientes não separa aqui:
     * ela só volta a separar se ganhar condição (aí junta pela
     * condição) — desagrupar linha já somada não é papel da
     * consolidação.
     */
    private static String clienteComRegraDe(OrderPreview preview, Map<Long, String> grupos) {

        if (preview.getCustomerId() != null
                && grupos.containsKey(preview.getCustomerId())) {

            return grupos.get(preview.getCustomerId());

        }

        List<String> gruposDasIdentidades = new ArrayList<>();

        for (OrderIdentity identity : identidadesDe(preview)) {

            String grupo = identity.customerId() == null
                    ? null : grupos.get(identity.customerId());

            if (grupo != null && !gruposDasIdentidades.contains(grupo)) {

                gruposDasIdentidades.add(grupo);

            }

        }

        if (gruposDasIdentidades.size() == 1) {

            return gruposDasIdentidades.get(0);

        }

        return null;

    }

    private static String meaningful(String text) {

        if (text == null || text.isBlank() || text.trim().equals("null")) {
            return null;
        }

        return text.trim();

    }

    /**
     * Identidades de um item. Item criado na mão, sem lista de
     * identidades, monta a identidade a partir dos campos singulares
     * quando eles existirem.
     */
    private static List<OrderIdentity> identidadesDe(OrderPreview preview) {

        if (preview.getIdentities() != null && !preview.getIdentities().isEmpty()) {

            return preview.getIdentities();

        }

        if (preview.getSequence() != null || preview.getCustomerId() != null) {

            return List.of(new OrderIdentity(
                    preview.getSequence(), preview.getCustomerId()));

        }

        return List.of();

    }

    /**
     * Chave de agrupamento da consolidação da tela de análise.
     * Só um dos campos de separação vem preenchido por vez, na
     * precedência: {@code condition} (junta), {@code instruction}
     * (agrupa pelo texto para avaliar), {@code customerId}
     * (cliente com regra sem condição/instrução separa) ou nenhum
     * (genérico agrupa).
     */
    private record ConsolidationKey(

            String product,

            String etiquetteCode,

            String condition,

            String instruction,

            String customerGroup

    ) {}

}
