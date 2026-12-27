package com.allancleitonppma.sscagent.application.ports;

import com.allancleitonppma.sscagent.domain.model.warehouse.AccessProfile;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;

import java.io.IOException;

public interface WarehouseLayoutRepository {

    WarehouseLayout loadLayout() throws IOException;

    AccessProfile loadAccessProfile() throws IOException;
}