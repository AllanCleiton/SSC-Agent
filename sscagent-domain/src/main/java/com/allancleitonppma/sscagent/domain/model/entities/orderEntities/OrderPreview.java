package com.allancleitonppma.sscagent.domain.model.entities.orderEntities;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class OrderPreview {
    private UUID id;
    private  String product;
    private String etiquetteCode;
    private double need;
    private  String condition;
    private String order;
    private  String instruction;

    /**
     * Cliente dono do pedido, quando ele tem regra própria
     * ({@code ClientCondition}). {@code null} = consolidação genérica:
     * o item pode mesclar com itens de outros clientes na consolidação.
     * Preenchido = item separado na consolidação, para a coleta aplicar
     * a regra daquele cliente.
     */
    private Long customerId;
    private Integer sequence;

    private List<OrderIdentity> identities = new ArrayList<>();
    private List<String> consolidateOrders = new ArrayList<>();

    public OrderPreview(
            UUID id,
            String product,
            double need,
            String condition,
            String order,
            String instruction
    ) {
        this.id = id;
        this.product = product;
        this.need = need;
        this.condition = condition;
        this.order = order;
        this.instruction = instruction;
    }

    public OrderPreview(){}

    public String getProduct() {
        return product;
    }

    public String getEtiquetteCode() {
        return etiquetteCode;
    }

    public void setEtiquetteCode(String etiquetteCode) {
        this.etiquetteCode = etiquetteCode;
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

    public void setOrder(String order) {
        this.order = order;
    }

    public void setProduct(String product) {
        this.product = product;
    }

    public void setNeed(double need) {
        this.need = need;
    }

    public void setCondition(String condition) {
        this.condition = condition;
    }

    public void setInstruction(String instruction) {
        this.instruction = instruction;
    }

    /**
     * @return id do cliente com regra própria, ou {@code null} se o item
     *         faz parte da consolidação genérica.
     */
    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public List<String> getConsolidateOrders() {
        return consolidateOrders;
    }

    public void setConsolidateOrders(List<String> consolidateOrders) {
        this.consolidateOrders = consolidateOrders;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public boolean updateNeed(String value) {

        double subtract = Double.parseDouble(value);

        if(subtract > this.need){
            return false;
        }

        this.need -= subtract;
        return true;
    }


    public Integer getSequence() { return sequence; }
    public void setSequence(Integer sequence) { this.sequence = sequence; }

    public List<OrderIdentity> getIdentities() { return identities; }
    public void setIdentities(List<OrderIdentity> identities) {
        this.identities = identities == null ? new ArrayList<>() : new ArrayList<>(identities);
    }
}
