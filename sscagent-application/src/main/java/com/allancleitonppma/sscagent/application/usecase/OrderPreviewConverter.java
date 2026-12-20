package com.allancleitonppma.sscagent.application.usecase;

import com.allancleitonppma.sscagent.application.services.InterpretationEngine;
import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;

import java.util.ArrayList;
import java.util.List;

public class OrderPreviewConverter {

    private final InterpretationEngine engine;

    public OrderPreviewConverter(InterpretationEngine engine){
        this.engine = engine;
    }


    public List<InterpretedOrder> converter(List<OrderPreview> orders){
        if(orders.isEmpty()){
            return List.of();
        }

        List<InterpretedOrder> interpretedOrders = new ArrayList<>();

        for(OrderPreview orderPreview: orders){
            if(orderPreview.getCondition() == null || orderPreview.getCondition().equals("null")  || orderPreview.getCondition().isBlank()){
                String etiquetteCode = orderPreview.getEtiquetteCode();
                if (etiquetteCode == null || etiquetteCode.isBlank()) {
                    etiquetteCode = orderPreview.getProduct();
                }

                InterpretedOrder interpreted = new InterpretedOrder(
                        orderPreview.getProduct(),
                        orderPreview.getNeed(),
                        orderPreview.getCondition(),
                        orderPreview.getOrder(),
                        orderPreview.getInstruction(),
                        null,
                        orderPreview.getCustomerId(),
                        etiquetteCode
                );

                interpreted.setSequence(orderPreview.getSequence());
                interpreted.setIdentities(orderPreview.getIdentities());

                interpretedOrders.add(interpreted);
            }else {

                interpretedOrders.add(engine.interpret(orderPreview));
            }
        }


        return interpretedOrders;
    }


}
