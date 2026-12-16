package com.allancleitonppma.sscagent.domain.model.entities.clientEntities;

import com.allancleitonppma.sscagent.domain.model.entities.productEntities.ProductCategory;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Condição de expedição cadastrada para um cliente: o percentual mínimo da
 * vida útil que o produto precisa ter de dias a vencer para poder ser
 * coletado para esse cliente.
 *
 * <p>O percentual é sobre os dias de produção (a vida útil da categoria).
 * Exemplo: vida útil de 90 dias e percentual de 60% → só coletar caixas com
 * pelo menos 54 dias a vencer (90 × 60%).</p>
 *
 * <p>O {@code customerId} é o ponto de conexão com o pedido (o número antes
 * do hífen no {@code Nome:} do PDF do romaneio); o {@code socialReason} é só
 * o nome de exibição do cliente e não identifica ninguém.</p>
 *
 * <p>Como o percentual é escolhido:</p>
 * <ul>
 *   <li>{@code conditionAll} ligado ({@code true}): vale o percentual geral
 *       ({@code shippingConditionAll}) para tudo e o mapa por categoria é
 *       ignorado;</li>
 *   <li>{@code conditionAll} desligado ({@code false} ou {@code null}): a
 *       categoria manda onde o mapa {@code shippingConditions} tiver entrada
 *       para ela; onde não tiver, o percentual geral é a reserva.</li>
 * </ul>
 *
 * <p>Domínio puro: esta classe não conhece JSON nem biblioteca nenhuma.
 * Quem carrega/salva o cadastro de clientes é a infraestrutura
 * (ClientConditionLoader, no módulo sscagent-infrastructure).</p>
 */
public class ClientCondition {

    private long customerId;

    private String socialReason;

    private Integer shippingConditionAll;

    private Boolean conditionAll;

    private final Map<ProductCategory, Integer> shippingConditions = new HashMap<>();

    /**
     * @param customerId           id do cliente (ponto de conexão com o pedido)
     * @param socialReason         razão social, só para exibição
     * @param conditionAll         ligado = percentual geral para tudo, mapa ignorado
     * @param shippingConditionAll percentual geral (0 a 100), ou {@code null}
     *                             se o cliente não tiver percentual geral
     */
    public ClientCondition(long customerId, String socialReason,
                           Boolean conditionAll, Integer shippingConditionAll) {
        this.customerId = validarCustomerId(customerId);
        this.socialReason = socialReason;
        this.conditionAll = conditionAll;
        this.shippingConditionAll = validarPercentual(shippingConditionAll);
    }

    /**
     * Construtor antigo, mantido para compatibilidade: delega para o novo
     * com {@code customerId} 0 (cliente ainda sem id ligado ao pedido).
     * Atenção: como {@code equals}/{@code hashCode} são pelo
     * {@code customerId}, dois cadastros criados por aqui (ambos com 0) são
     * considerados o mesmo cliente.
     */
    public ClientCondition(String socialReason, Boolean conditionAll,
                           Integer shippingConditionAll) {
        this(0, socialReason, conditionAll, shippingConditionAll);
    }

    /**
     * Percentual que vale para a categoria informada, aplicando a regra do
     * cadastro: {@code conditionAll} ligado → percentual geral (mapa
     * ignorado); desligado → entrada da categoria no mapa, se houver, senão
     * o percentual geral como reserva. Categoria {@code null} (produto sem
     * categoria) cai direto na reserva.
     *
     * <p>É regra do cadastro, não da estratégia: aqui só se decide qual
     * percentual vale; transformar o percentual em dias mínimos e coletar
     * continua sendo trabalho de quem coleta.</p>
     *
     * @return o percentual aplicável, ou vazio se não houver nenhum
     *         cadastrado para o caso (sem entrada no mapa e sem geral)
     */
    public Optional<Integer> percentualPara(ProductCategory categoria) {
        if (!Boolean.TRUE.equals(conditionAll) && categoria != null) {
            Integer percentualDaCategoria = shippingConditions.get(categoria);
            if (percentualDaCategoria != null) {
                return Optional.of(percentualDaCategoria);
            }
        }
        return Optional.ofNullable(shippingConditionAll);
    }

    public long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(long customerId) {
        this.customerId = validarCustomerId(customerId);
    }

    public String getSocialReason() {
        return socialReason;
    }

    public void setSocialReason(String socialReason) {
        this.socialReason = socialReason;
    }

    public Integer getShippingConditionAll() {
        return shippingConditionAll;
    }

    /** Percentual geral: se presente, tem que estar entre 0 e 100. */
    public void setShippingConditionAll(Integer shippingConditionAll) {
        this.shippingConditionAll = validarPercentual(shippingConditionAll);
    }

    public Boolean getConditionAll() {
        return conditionAll;
    }

    public void setConditionAll(Boolean conditionAll) {
        this.conditionAll = conditionAll;
    }

    /**
     * Percentuais por categoria (chave = categoria, pelo nome). O mapa é
     * preenchido direto pelo getter, então os valores colocados aqui não
     * passam pela validação de 0 a 100 — quem preenche tem que garantir
     * percentuais entre 0 e 100 (o ClientConditionLoader confere ao ler e
     * ao salvar o JSON).
     */
    public Map<ProductCategory, Integer> getShippingConditions() {
        return shippingConditions;
    }

    private static long validarCustomerId(long customerId) {
        if (customerId < 0) {
            throw new IllegalArgumentException(
                    "customerId do cliente não pode ser negativo, veio: " + customerId);
        }
        return customerId;
    }

    private static Integer validarPercentual(Integer percentual) {
        if (percentual != null && (percentual < 0 || percentual > 100)) {
            throw new IllegalArgumentException(
                    "percentual da condição do cliente tem que estar entre 0 e 100, "
                            + "veio: " + percentual);
        }
        return percentual;
    }

    /** Dois cadastros são o mesmo cliente se tiverem o mesmo customerId. */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ClientCondition other)) {
            return false;
        }
        return customerId == other.customerId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(customerId);
    }

    @Override
    public String toString() {
        return "ClientCondition{customerId=" + customerId
                + ", socialReason='" + socialReason + '\''
                + ", conditionAll=" + conditionAll
                + ", shippingConditionAll=" + shippingConditionAll
                + ", shippingConditions=" + shippingConditions + '}';
    }
}

