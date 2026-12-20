package com.allancleitonppma.sscagent.domain.model.entities.pickingEntities;

import com.allancleitonppma.sscagent.domain.model.entities.mapResultEntities.PickingLine;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.Order;
import com.allancleitonppma.sscagent.domain.model.entities.productEntities.StockBox;
import com.allancleitonppma.sscagent.domain.model.entities.stockEntities.Pallet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class PickingMap {
    private final String id = UUID.randomUUID().toString();
    private final List<InterpretedOrder> orders = new ArrayList<>();
    private final List<Pallet> pallets = new ArrayList<>();
    private final List<StockBox> boxes = new ArrayList<>();
    private Pallet palletToRemoveBoxes;
    private Integer quantityToRemove;
    private boolean orderSatisfied;
    private Double deficit;

    /**
     * Caixas pedidas, já convertidas do need em kg pela estratégia
     * (need / peso líquido de uma caixa de referência). Fica {@code null}
     * quando não foi possível converter, por falta de caixa de referência.
     */
    private Integer requestedBoxes;

    private PickingLine pickingLine;

    /**
     * Descrição da regra do cliente quando este mapa foi coletado pela
     * ClientStrategy (ex.: "validade mínima de 80% da vida útil
     * (mín. 72 dias a vencer)"). É o sinal que o formatador usa para
     * apresentar o mapa como pedido especial, com sequência e cliente
     * no cabeçalho. {@code null} nos mapas comuns e nos de condição
     * (esses se identificam pela expressão do pedido).
     */
    private String clientRuleDescription;

    public String getClientRuleDescription() {
        return clientRuleDescription;
    }

    public void setClientRuleDescription(String clientRuleDescription) {
        this.clientRuleDescription = clientRuleDescription;
    }

    public String getId() {
        return id;
    }

    public List<InterpretedOrder> getOrders() {
        return orders;
    }

    public List<Pallet> getPallets() {
        return pallets;
    }

    public List<StockBox> getBoxes() {
        return boxes;
    }

    public Pallet getPalletToRemoveBoxes() {
        return palletToRemoveBoxes;
    }

    public void setPalletToRemoveBoxes(Pallet palletToRemoveBoxes) {
        this.palletToRemoveBoxes = palletToRemoveBoxes;
    }

    public Integer getQuantityToRemove() {
        return quantityToRemove;
    }

    public void setQuantityToRemove(Integer quantityToRemove) {
        this.quantityToRemove = quantityToRemove;
    }

    public PickingLine getPickingLine() {
        return pickingLine;
    }

    public boolean isOrderSatisfied() {
        return orderSatisfied;
    }

    public Double getDeficit() {
        return deficit;
    }

    public void setDeficit(Double deficit) {
        this.deficit = deficit;
    }

    public void setOrderSatisfied(boolean orderSatisfied) {
        this.orderSatisfied = orderSatisfied;
    }

    public Integer getRequestedBoxes() {
        return requestedBoxes;
    }

    public void setRequestedBoxes(Integer requestedBoxes) {
        this.requestedBoxes = requestedBoxes;
    }

    /**
     * Caixas planejadas neste mapa: soma das caixas dos paletes pegos,
     * contando do palete parcial só o {@code quantityToRemove}. Derivado
     * dos paletes do mapa, sem depender da lista de caixas.
     *
     * <p>Exceção: quando a estratégia planeja menos caixas de um palete
     * do que o total dele — é o caso da UserProfileStrategy, que conta só
     * as caixas casadas com o perfil (ex.: só as C/8 de um palete com 50
     * caixas) — o palete no mapa continua sendo o palete inteiro, e o
     * número certo vem de {@link #setPlannedBoxes(Integer)}. Quando esse
     * valor explícito está presente, ele vale; sem ele, vale a conta
     * derivada daqui (compatível com StandardStrategy e WholesaleStrategy,
     * que planejam o palete inteiro).</p>
     */
    private Integer plannedBoxes;

    /**
     * Fixa o número de caixas planejadas, quando ele não é a soma dos
     * paletes do mapa (perfil: só as caixas casadas de cada palete).
     * Null volta para a conta derivada dos paletes.
     */
    public void setPlannedBoxes(Integer plannedBoxes) {
        this.plannedBoxes = plannedBoxes;
    }

    public int getPlannedBoxes() {
        if (plannedBoxes != null) {
            return plannedBoxes;
        }
        int planned = 0;
        for (Pallet pallet : pallets) {
            planned += pallet.getExpectedBoxCount();
        }
        if (palletToRemoveBoxes != null && quantityToRemove != null) {
            planned -= palletToRemoveBoxes.getExpectedBoxCount() - quantityToRemove;
        }
        return planned;
    }

    /**
     * No modelo por caixas, o pedido está satisfeito quando as caixas
     * planejadas cobrem as caixas pedidas, e o deficit sai em quantidade
     * de caixas. Sem caixas pedidas ({@code requestedBoxes == null}, falta
     * de caixa de referência para converter), não dá para afirmar que o
     * pedido foi atendido: {@code orderSatisfied=false} e
     * {@code deficit=null}.
     */
    public boolean orderSatisfied() {
        if (requestedBoxes == null) {
            orderSatisfied = false;
            deficit = null;
            return false;
        }

        int plannedBoxes = getPlannedBoxes();

        if (plannedBoxes >= requestedBoxes) {
            orderSatisfied = true;
            deficit = null;
            return true;
        }

        deficit = (double) (requestedBoxes - plannedBoxes);
        orderSatisfied = false;
        return false;
    }
}
