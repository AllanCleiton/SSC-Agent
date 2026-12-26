package com.allancleitonppma.sscagent.infrastructure.adapters.sqlite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class MirrorDatabase {

    private final Path databaseFile;

    public MirrorDatabase(Path databaseFile) {
        this.databaseFile = databaseFile;
    }

    public Connection open() throws IOException {
        try {
            if (databaseFile.getParent() != null) {
                Files.createDirectories(databaseFile.getParent());
            }
            Connection connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + databaseFile.toAbsolutePath());
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                createTables(statement);
            }
            return connection;
        } catch (SQLException e) {
            throw new IOException("Erro ao abrir o espelho SQLite: "
                    + e.getMessage(), e);
        }
    }

    private void createTables(Statement statement) throws SQLException {
        statement.execute("""
                CREATE TABLE IF NOT EXISTS snapshot (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    imported_at TEXT NOT NULL,
                    source TEXT NOT NULL
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS pallet (
                    snapshot_id INTEGER NOT NULL REFERENCES snapshot(id),
                    pallet_id TEXT NOT NULL,
                    product_code TEXT,
                    sankhya_id TEXT,
                    address TEXT,
                    total_boxes INTEGER,
                    days_to_expire INTEGER,
                    PRIMARY KEY (snapshot_id, pallet_id)
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS box (
                    snapshot_id INTEGER NOT NULL REFERENCES snapshot(id),
                    box_id TEXT NOT NULL,
                    pallet_id TEXT,
                    sankhya_id TEXT,
                    integration_code TEXT,
                    address TEXT,
                    days_to_expire INTEGER,
                    expiration_date TEXT,
                    packages INTEGER,
                    weight REAL,
                    production_date TEXT,
                    PRIMARY KEY (snapshot_id, box_id)
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS picking_run (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    created_at TEXT NOT NULL,
                    mode TEXT NOT NULL,
                    result TEXT
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS allocation_line (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    run_id INTEGER NOT NULL REFERENCES picking_run(id),
                    map_index INTEGER,
                    pallet_id TEXT,
                    boxes_removed INTEGER,
                    partial INTEGER
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS used_box (
                    box_id TEXT PRIMARY KEY,
                    pallet_id TEXT,
                    run_id INTEGER REFERENCES picking_run(id),
                    used_at TEXT NOT NULL
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS last_visited_pallet (
                    product_code TEXT PRIMARY KEY,
                    pallet_id TEXT NOT NULL
                )""");

    }
}