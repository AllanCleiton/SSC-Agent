package com.allancleitonppma.sscagent.desktop.dto;

import java.util.UUID;

/**
 * Linha da tabela da tela de análise/consolidação (aba Ordem de
 * Carga). O {@code id} é o identificador da linha (o mesmo do
 * OrderPreview) e a {@code sequence} traz a(s) sequência(s) do(s) pedido(s)
 * agrupado(s) na linha, ex.: "4, 5, 6" — é com ela que o Allan
 * referencia a linha no PDF físico.
 */
public class OrderDTO {
    UUID id;
    String sequence;
    String product;
    String need;
    String condition;
    String order;
    String instruction;

    String status;



    public OrderDTO(UUID id, String sequence, String product, String need, String condition, String order, String instruction) {
        this.id = id;
        this.sequence = sequence;
        this.product = product;
        this.need = need;
        this.condition = condition;
        this.order = order;
        this.instruction = instruction;
    }

    /**
     * Construtor compatível com os pontos que ainda não passam a
     * sequências: id + produto + necessidade + condição + pedido +
     * instrução, do jeito que a tabela já montava.
     */
    public OrderDTO(UUID id, String product, String need, String condition, String order, String instruction) {
        this(id, null, product, need, condition, order, instruction);
    }

    public OrderDTO(){};

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getSequence() {
        return sequence;
    }

    public void setSequence(String sequence) {
        this.sequence = sequence;
    }

    public String getProduct() {
        return product;
    }

    public void setProduct(String product) {
        this.product = product;
    }

    public String getNeed() {
        return need;
    }

    public void setNeed(String need) {
        this.need = need;
    }

    public String getCondition() {
        return condition;
    }

    public void setCondition(String condition) {
        this.condition = condition;
    }

    public String getOrder() {
        return order;
    }

    public void setOrder(String order) {
        this.order = order;
    }

    public String getInstruction() {
        return instruction;
    }

    public void setInstruction(String instruction) {
        this.instruction = instruction;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
