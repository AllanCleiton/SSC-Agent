package com.allancleitonppma.sscagent.application.ports;

import com.allancleitonppma.sscagent.domain.model.entities.pickingEntities.PickingMap;

import java.io.IOException;

public interface StockUpdate {

    void applyMap(PickingMap map) throws IOException;
}