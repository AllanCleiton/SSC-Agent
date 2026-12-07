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

    public Integer getQuantityToRemove() {
        return quantityToRemove;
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

    public boolean orderSatisfied(){
        double necessity = 0.0;
        double howMuchIHave = 0.0;

        for (InterpretedOrder order:  orders){
            necessity += order.getNeed();
        }

        if( !boxes.isEmpty()){
            for (StockBox box: boxes){
                howMuchIHave += box.getNetWeight();
            }
        }


        if (howMuchIHave >= necessity){
            orderSatisfied = true;
            return true;
        }

        deficit = necessity - howMuchIHave;

        orderSatisfied = false;

        return false;
    }
}
