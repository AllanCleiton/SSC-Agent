package com.allancleitonppma.sscagent.infrastructure.adapters.sag;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class SagConnection {

    private final SagDatabaseConfig config;

    public SagConnection(SagDatabaseConfig config) {
        this.config = config;
    }

    public Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection(config.jdbcUrl(), config.user(), config.password());
        //trexo para apenas leitura.
        connection.setReadOnly(true);
        return connection;
    }

    public boolean test() {
        if (!config.isConfigured()) {
            return false;
        }
        try (Connection connection = open()) {
            return connection.isValid(5);
        } catch (SQLException e) {
            return false;
        }
    }
}