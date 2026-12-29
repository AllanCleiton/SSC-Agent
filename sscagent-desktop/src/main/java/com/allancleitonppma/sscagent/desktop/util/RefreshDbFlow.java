package com.allancleitonppma.sscagent.desktop.util;

import com.allancleitonppma.sscagent.application.ports.PalletReader;
import com.allancleitonppma.sscagent.application.ports.StockBoxReader;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.io.IOException;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Conduz o fluxo do botão Refresh DB: testa a fonte externa,
 * sincroniza dela quando responde e, quando não responde,
 * pede confirmação antes de cair para as planilhas.
 * A controller só chama {@link #run()} e cuida da tela.
 */
public class RefreshDbFlow {

    private final MirrorRefreshService service;
    private final PalletReader externalPallets;
    private final StockBoxReader externalBoxes;
    private final BooleanSupplier externalAvailable;
    private final String externalSource;

    public RefreshDbFlow(MirrorRefreshService service,
                         PalletReader externalPallets,
                         StockBoxReader externalBoxes,
                         BooleanSupplier externalAvailable,
                         String externalSource) {
        this.service = service;
        this.externalPallets = externalPallets;
        this.externalBoxes = externalBoxes;
        this.externalAvailable = externalAvailable;
        this.externalSource = externalSource;
    }

    /**
     * Executa o refresh e retorna a fonte usada, ou vazio se o
     * usuário cancelou o fallback para as planilhas.
     */
    public Optional<String> run() throws IOException {
        if (externalAvailable.getAsBoolean()) {
            // Banco respondeu: foto nova direto da fonte externa.
            return Optional.of(service.refreshFromExternal(
                    externalPallets, externalBoxes, externalSource));
        }
        // Banco não respondeu: nunca cair para o Excel em silêncio,
        // foto velha disfarçada de nova é pior que erro.
        if (!confirmExcelFallback()) {
            return Optional.empty();
        }
        service.refreshFromExcel();
        return Optional.of("planilhas Excel");
    }

    /**
     * Versão para a tela: testa e lê fora da thread do JavaFX,
     * mas pergunta ao usuário na thread dela. Chama onDone no fim,
     * dê certo, cancele ou quebre.
     */
    public void runAsync(java.util.function.Consumer<String> onSource,
                         java.util.function.Consumer<Exception> onError,
                         Runnable onDone) {
        Thread thread = new Thread(() -> {
            try {
                if (externalAvailable.getAsBoolean()) {
                    String source = service.refreshFromExternal(
                            externalPallets, externalBoxes, externalSource);
                    javafx.application.Platform.runLater(() -> onSource.accept(source));
                    return;
                }
                // Banco não respondeu: pergunta na thread da tela e
                // espera a resposta antes de decidir.
                var answer = new java.util.concurrent.CompletableFuture<Boolean>();
                javafx.application.Platform.runLater(
                        () -> answer.complete(confirmExcelFallback()));
                if (!answer.get()) {
                    return;
                }
                service.refreshFromExcel();
                javafx.application.Platform.runLater(
                        () -> onSource.accept("planilhas Excel"));
            } catch (Exception e) {
                javafx.application.Platform.runLater(() -> onError.accept(e));
            } finally {
                javafx.application.Platform.runLater(onDone);
            }
        }, "sscagent-refresh-db");
        thread.setDaemon(true);
        thread.start();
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