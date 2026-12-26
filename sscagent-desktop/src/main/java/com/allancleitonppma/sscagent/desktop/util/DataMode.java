package com.allancleitonppma.sscagent.desktop.util;
import java.util.concurrent.atomic.AtomicLong;

public final class DataMode {

    private static boolean databaseMode;

    private static final AtomicLong stockVersion = new AtomicLong();


    private DataMode() {
    }

    public static boolean isDatabaseMode() {
        return databaseMode;
    }

    public static void setDatabaseMode(boolean databaseMode) {
        DataMode.databaseMode = databaseMode;
    }

    /**
     * Versão atual do estoque. Sobe quando o estoque muda
     * (baixa do Imprimir, Refresh DB); quem guarda cache
     * compara com a versão da sua cópia para saber se venceu.
     */
    public static long stockVersion() {
        return stockVersion.get();
    }

    public static void markStockChanged() {
        stockVersion.incrementAndGet();
    }
}