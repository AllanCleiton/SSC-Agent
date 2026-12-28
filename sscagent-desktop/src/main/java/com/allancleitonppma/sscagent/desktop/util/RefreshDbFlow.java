package com.allancleitonppma.sscagent.desktop.util;

import com.allancleitonppma.sscagent.application.ports.StockSnapshotReader;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.io.IOException;
import java.util.Optional;

/**
 * Conduz o fluxo do botão Refresh DB: testa a fonte externa,
 * sincroniza dela quando responde e, quando não responde,
 * pede confirmação antes de cair para as planilhas.
 * A controller só chama {@link #run()} e cuida da tela.
 */
public class RefreshDbFlow {

    private final MirrorRefreshService service;
    private final StockSnapshotReader externalReader;

    public RefreshDbFlow(MirrorRefreshService service,
                         StockSnapshotReader externalReader) {
        this.service = service;
        this.externalReader = externalReader;
    }

    /**
     * Executa o refresh. Deve ser chamado fora da thread da tela
     * para a leitura, mas a confirmação precisa da thread da tela:
     * por isso o teste de disponibilidade vem antes, e quem chama
     * decide a ordem. Retorna a fonte usada, ou vazio se o usuário
     * cancelou.
     */
    public Optional<String> run() throws IOException {
        if (externalReader.isAvailable()) {
            // Banco respondeu: foto nova direto da fonte externa.
            return Optional.of(service.refreshFromExternal(externalReader));
        }
        // Banco não respondeu: nunca cair para o Excel em silêncio,
        // foto velha disfarçada de nova é pior que erro.
        if (!confirmExcelFallback()) {
            return Optional.empty();
        }
        service.refreshFromExcel();
        return Optional.of("planilhas Excel");
    }

    /** Pergunta ao usuário se aceita carregar das planilhas. */
    private boolean confirmExcelFallback() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Banco de dados indisponível");
        alert.setHeaderText("O banco de dados não respondeu.");
        alert.setContentText("Deseja carregar os dados das planilhas Excel?");
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.OK;
    }
}