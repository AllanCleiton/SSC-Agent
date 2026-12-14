package com.allancleitonppma.sscagent.domain.model.entities.pickingEntities;

import com.allancleitonppma.sscagent.domain.model.entities.mapResultEntities.PickingLine;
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
    private Integer plannedBoxes;
    /**
     * Caixas pedidas, já convertidas do need em kg pela estratégia
     * (need / peso líquido de uma caixa de referência). Fica {@code null}
     * quando não foi possível converter, por falta de caixa de referência.
     */
    private Integer requestedBoxes;

    private PickingLine pickingLine;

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
     */
    public int getPlannedBoxes() {
        if (plannedBoxes != null) {
            return plannedBoxes;
        }
        int plannedBoxes = 0;
        for (Pallet pallet : pallets) {
            plannedBoxes += pallet.getExpectedBoxCount();
        }
        if (palletToRemoveBoxes != null && quantityToRemove != null) {
            plannedBoxes -= palletToRemoveBoxes.getExpectedBoxCount() - quantityToRemove;
        }
        return plannedBoxes;
    }

    public void setPlannedBoxes(Integer plannedBoxes) {
        this.plannedBoxes = plannedBoxes;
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
