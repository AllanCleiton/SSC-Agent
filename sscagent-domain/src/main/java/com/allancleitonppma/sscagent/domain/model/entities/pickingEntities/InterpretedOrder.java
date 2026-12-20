package com.allancleitonppma.sscagent.domain.model.entities.pickingEntities;


import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.CandidateStock;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderIdentity;

import java.util.ArrayList;
import java.util.List;

public class InterpretedOrder {
    private final String product;
    public  String etiquetteCode;
    private final double need;
    private final String condition;
    private final String order;
    private final String instruction;

    private final Expression expression;

    /**
     * Cliente dono do pedido, quando ele tem regra própria
     * ({@code ClientCondition}). {@code null} = consolidação genérica,
     * sem regra de cliente para aplicar na coleta.
     */
    private final Long customerId;
    private Integer sequence;

    private List<OrderIdentity> identities = new ArrayList<>();

    private List<CandidateStock> candidateStocks = new ArrayList<>();

    public InterpretedOrder(
            String product,
            double need,
            String condition,
            String order,
            String instruction,
            Expression expression,
            String etiquetteCode
    ) {
        this(product, need, condition, order, instruction, expression, null, etiquetteCode);
    }

    public InterpretedOrder(
            String product,
            double need,
            String condition,
            String order,
            String instruction,
            Expression expression,
            Long customerId


    ) {
        this.product = product;
        this.need = need;
        this.condition = condition;
        this.order = order;
        this.instruction = instruction;
        this.expression = expression;
        this.customerId = customerId;
    }

    public InterpretedOrder(
            String product,
            double need,
            String condition,
            String order,
            String instruction,
            Expression expression,
            Long customerId,
            String etiquetteCode

    ) {
        this.product = product;
        this.need = need;
        this.condition = condition;
        this.order = order;
        this.instruction = instruction;
        this.expression = expression;
        this.customerId = customerId;
        this.etiquetteCode = etiquetteCode;
    }

    public String getProduct() {
        return product;
    }

    public double getNeed() {
        return need;
    }

    public String getCondition() {
        return condition;
    }

    public String getOrder() {
        return order;
    }

    public String getInstruction() {
        return instruction;
    }

    public Expression getExpression() {
        return expression;
    }

    /**
     * @return id do cliente com regra própria, ou {@code null} se o item
     *         faz parte da consolidação genérica.
     */
    public Long getCustomerId() {
        return customerId;
    }

    public List<CandidateStock> getCandidateStocks() {
        return candidateStocks;
    }

    public void setCandidateStocks(List<CandidateStock> candidateStocks) {
        this.candidateStocks = candidateStocks;
    }

    public String getEtiquetteCode() {
        return etiquetteCode;
    }

    public void setEtiquetteCode(String etiquetteCode) {
        this.etiquetteCode = etiquetteCode;
    }

    @Override
    public String toString() {
        return "InterpretedOrder{" +'\n' +
                "product='" + product + '\n' +
                ", need=" + need + '\n'+
                ", condition='" + condition + '\n'+
                ", order='" + order + '\n'+
                ", instruction='" + instruction + '\n'+
                ", customerId=" + customerId + '\n'+
                ", candidateStocks=" + candidateStocks +
                '}';
    }

    public Integer getSequence() { return sequence; }
    public void setSequence(Integer sequence) { this.sequence = sequence; }

    public List<OrderIdentity> getIdentities() { return identities; }
    public void setIdentities(List<OrderIdentity> identities) {
        this.identities = identities == null ? new ArrayList<>() : new ArrayList<>(identities);
    }
}
