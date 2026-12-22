package me.Fupery.ArtMap.IO.Database;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.locks.ReentrantLock;



public class SQLiteDatabase {
    protected final File dbFile;
    private final ReentrantLock connectionLock = new ReentrantLock(true);

    public SQLiteDatabase(File dbFile) {
        this.dbFile = dbFile;
    }

    protected Connection getConnection() throws SQLException {
        // SQLite creates the file if necessary. Each statement owns and closes its connection.
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver is unavailable", e);
        }
        return DriverManager.getConnection("jdbc:sqlite:" + dbFile);
    }

    protected void initialize(SQLiteTable... tables) throws SQLException {
        for (SQLiteTable table : tables) {
            table.create();
        }
    }

    public ReentrantLock getLock() {
        return connectionLock;
    }
}
