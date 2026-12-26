package com.allancleitonppma.sscagent.desktop.util;

public final class DataMode {

    private static boolean databaseMode;

    private DataMode() {
    }

    public static boolean isDatabaseMode() {
        return databaseMode;
    }

    public static void setDatabaseMode(boolean databaseMode) {
        DataMode.databaseMode = databaseMode;
    }
}