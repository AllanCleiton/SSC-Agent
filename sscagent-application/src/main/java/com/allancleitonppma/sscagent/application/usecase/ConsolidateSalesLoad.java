package com.allancleitonppma.sscagent.application.usecase;

import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.ItemOrder;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.Order;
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
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;

/**
 * Consolidação da carga de vendas: itens iguais (mesmo produto,
 * etiqueta, condição e instrução) viram um {@link OrderPreview} só,
 * somando a necessidade e reunindo os pedidos de origem.
 *
 * <p>Separação por cliente (base da ClientStrategy): cliente que tem
 * regra própria ({@code ClientCondition}) não mescla com a
 * consolidação genérica. Os itens dele formam um grupo próprio,
 * identificado pelo {@code customerId}, para a coleta aplicar a regra
 * daquele cliente. Itens do mesmo cliente mesclam entre si; cliente
 * sem regra continua mesclando com _todo mundo, como sempre, e o
 * resultado sai com {@code customerId} {@code null}.</p>
 *
 * <p>Exemplo: 90 kg do produto 5020 no total, sendo 10 kg de um cliente
 * com regra -&gt; saem dois itens: 80 kg genérico ({@code customerId}
 * {@code null}) + 10 kg daquele cliente.</p>
 */
public class ConsolidateSalesLoad {

    static List<OrderPreview> previews = new ArrayList<>();

    private static void preConsolidat(Path path, ImportSalesLoadUseCase ImportSalesLoad) throws IOException {

        //RECEBE A ORDEM DE CARGA IMPORTADA PELO ImportSalesLoadUser Case

        SalesLoad salesLoad = ImportSalesLoad.execute(path);

        //ITERA SOBRE AS ORDENS DE CARGA salesLoad

        for (Order order : salesLoad.Orders) {

            //PARA CATA OrderItem da order.lines faca.

            for (ItemOrder itemOrder : order.lines) {

                OrderPreview orderPreview = new OrderPreview();

                orderPreview.setOrder(String.valueOf(order.orderId));

                orderPreview.setInstruction(String.valueOf(order.loadingInstruction));

                orderPreview.setProduct(String.valueOf(itemOrder.productCode));

                orderPreview.setEtiquetteCode(
                        itemOrder.etiquetteCode == null || itemOrder.etiquetteCode.isBlank()
                                ? String.valueOf(itemOrder.productCode)
                                : itemOrder.etiquetteCode
                );

                orderPreview.setNeed(itemOrder.quantity);

                orderPreview.setCondition(String.valueOf(itemOrder.condition));

                // Guarda de qual cliente veio o item (o número antes do
                // hífen no campo Nome do PDF). Quem decide se esse
                // cliente separa na consolidação é o conjunto de
                // clientes com regra passado ao consolidate(...).
                orderPreview.setCustomerId(order.customerId);
                orderPreview.setSequence(order.sequence);
                orderPreview.setIdentities(List.of( new OrderIdentity(order.sequence, order.customerId) ));

                previews.add(orderPreview);

            }

        }

    }

    /**
     * Consolidação sem separação por cliente: comportamento de sempre,
     * todo mundo mescla na consolidação genérica.
     */
    public static List<OrderPreview> consolidate(Path path, ImportSalesLoadUseCase salesLoadUseCase, List<OrderPreview> ordes) throws IOException {
        return consolidate(path, salesLoadUseCase, ordes, Set.of());
    }

    /**
     * Consolida separando os clientes com regra.
     *
     * @param customerIdsComRegra ids dos clientes que têm
     *                            {@code ClientCondition}; {@code null}
     *                            ou vazio = ninguém separa, igual à
     *                            consolidação de sempre
     */
    public static List<OrderPreview> consolidate(Path path, ImportSalesLoadUseCase salesLoadUseCase, List<OrderPreview> ordes, Set<Long> customerIdsComRegra) throws IOException {

        //Aqui ele chama o metodo preConsolidat, que transformou cada Order order em OrderPreview previews

        if(salesLoadUseCase == null && !(ordes.isEmpty())){

            previews.clear();

            previews.addAll(ordes);

        }else if(salesLoadUseCase != null){

            preConsolidat(path, salesLoadUseCase);

        }

        Set<Long> comRegra = customerIdsComRegra == null ? Set.of() : customerIdsComRegra;

        Map<ConsolidationKey, OrderPreview> consolidated = new LinkedHashMap<>();

        for (OrderPreview preview : previews) {

            boolean temCondicao = preview.getCondition() != null
                    && !preview.getCondition().isBlank()
                    && !preview.getCondition().equals("null");
            boolean clienteComRegra = preview.getCustomerId() != null
                    && comRegra.contains(preview.getCustomerId());

            Long customerId = temCondicao || clienteComRegra
                    ? preview.getCustomerId() : null;
            Integer sequence = temCondicao ? preview.getSequence() : null;

            ConsolidationKey key = new ConsolidationKey(

                    preview.getProduct(),

                    preview.getEtiquetteCode(),

                    preview.getCondition(),

                    preview.getInstruction(),

                    customerId,

                    sequence

            );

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

                // Grupo de cliente com regra carrega o customerId;
                // grupo genérico fica null.
                result.setIdentities(identidadesDe(preview));

                result.getConsolidateOrders().add(preview.getOrder());

                consolidated.put(key, result);

            } else {

                result.setNeed(

                        result.getNeed() + preview.getNeed()

                );

                for (OrderIdentity identidade : identidadesDe(preview)) {
                    if (!result.getIdentities().contains(identidade)) {
                        result.getIdentities().add(identidade);
                    }
                }

                if (!result.getConsolidateOrders()

                        .contains(preview.getOrder())) {

                    result.getConsolidateOrders()

                            .add(preview.getOrder());

                }

            }

        }

        for (OrderPreview result : consolidated.values()) {
            var clientes = result.getIdentities().stream()
                    .map(OrderIdentity::customerId).distinct().toList();
            result.setCustomerId(clientes.size() == 1 ? clientes.get(0) : null);

            var sequencias = result.getIdentities().stream()
                    .map(OrderIdentity::sequence).distinct().toList();
            result.setSequence(sequencias.size() == 1 ? sequencias.get(0) : null);
        }

        previews.clear();

        return consolidated.values().stream().toList();

    }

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
     * Chave de agrupamento da consolidação. O {@code customerId} só vem
     * preenchido para cliente com regra; para os demais é {@code null},
     * então todos caem na mesma chave genérica.
     */
    private record ConsolidationKey(

            String product,

            String etiquetteCode,

            String condition,

            String instruction,

            Long customerId,
            Integer sequence

    ) {}

}

