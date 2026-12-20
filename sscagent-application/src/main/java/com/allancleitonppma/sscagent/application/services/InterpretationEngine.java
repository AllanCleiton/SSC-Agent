package com.allancleitonppma.sscagent.application.services;

import com.allancleitonppma.sscagent.domain.model.entities.orderEntities.OrderPreview;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.Expression;
import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.InterpretedOrder;

public class InterpretationEngine {
        private final ConditionParser parser;

        public InterpretationEngine() {
            this.parser = new ConditionParser();
        }

        public InterpretedOrder interpret(OrderPreview order) {

            Expression expression =
                    parser.parse(order.getCondition());

            String etiquetteCode = order.getEtiquetteCode();
            if (etiquetteCode == null || etiquetteCode.isBlank()) {
                etiquetteCode = order.getProduct();
            }

            InterpretedOrder interpreted = new InterpretedOrder(
                    order.getProduct(),
                    order.getNeed(),
                    order.getCondition(),
                    order.getOrder(),
                    order.getInstruction(),
                    expression,
                    order.getCustomerId(),
                    etiquetteCode
            );

            interpreted.setSequence(order.getSequence());
            interpreted.setIdentities(order.getIdentities());

            return interpreted;

        }
}
