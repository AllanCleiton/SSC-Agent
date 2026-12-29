package com.allancleitonppma.sscagent.infrastructure.adapters.sag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record SagDatabaseConfig(String host, int port, String database, String user, String password, String company) {

    public static SagDatabaseConfig load(Path file) throws IOException {
        Properties props = new Properties();
        // Sem arquivo de configuração, o banco simplesmente não
        // está configurado: quem chama oferece as planilhas.
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
            }
        }
        return new SagDatabaseConfig(
                props.getProperty("sag.host", "").trim(),
                Integer.parseInt(props.getProperty("sag.port", "1433").trim()),
                props.getProperty("sag.database", "").trim(),
                props.getProperty("sag.user", "").trim(),
                props.getProperty("sag.password", ""),
                props.getProperty("sag.company", "").trim());
    }

    public boolean isConfigured() {
        return !host.isBlank() && !database.isBlank() && !user.isBlank();
    }

    public String jdbcUrl() {
        return "jdbc:sqlserver://" + host + ":" + port
                + ";databaseName=" + database
                + ";encrypt=false;trustServerCertificate=true";
    }
}