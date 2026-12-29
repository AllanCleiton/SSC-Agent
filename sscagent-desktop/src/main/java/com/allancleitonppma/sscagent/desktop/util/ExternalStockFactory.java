package com.allancleitonppma.sscagent.desktop.util;

import com.allancleitonppma.sscagent.infrastructure.adapters.sag.SagBoxReader;
import com.allancleitonppma.sscagent.infrastructure.adapters.sag.SagConnection;
import com.allancleitonppma.sscagent.infrastructure.adapters.sag.SagDatabaseConfig;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Monta o fluxo de refresh com a fonte externa atual (SAG).
 * Trocar de ERP ou de empresa é trocar esta montagem:
 * controller, fluxo e serviço não mudam.
 */
public class ExternalStockFactory {

    public static RefreshDbFlow createRefreshFlow() throws IOException {
        SagDatabaseConfig config = SagDatabaseConfig.load(Path.of("Data", "database.properties"));
        SagBoxReader sag = new SagBoxReader(new SagConnection(config), config);

        return new RefreshDbFlow(new MirrorRefreshService(), sag, sag, sag::isAvailable, "SAG");
    }
}