package com.dayflow.zero.common;

import java.sql.SQLException;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.support.SQLExceptionSubclassTranslator;
import org.springframework.jdbc.support.SQLExceptionTranslator;
import org.springframework.lang.Nullable;

/**
 * SQLite-aware Spring JDBC SQLExceptionTranslator.
 *
 * <p>sqlite-jdbc emits SQLState=null with vendor error codes (e.g., 19 = SQLITE_CONSTRAINT),
 * which Spring's default translator maps to UncategorizedSQLException. This translator maps
 * constraint and lock errors to standard Spring DAO exceptions.
 */
public class SqliteExceptionTranslator implements SQLExceptionTranslator {

    private static final int SQLITE_BUSY = 5;
    private static final int SQLITE_LOCKED = 6;
    private static final int SQLITE_CONSTRAINT = 19;

    private final SQLExceptionTranslator fallback = new SQLExceptionSubclassTranslator();

    @Override
    @Nullable
    public DataAccessException translate(String task, @Nullable String sql, SQLException ex) {
        int code = ex.getErrorCode();
        int primaryCode = code & 0xFF;
        String msg = ex.getMessage() != null ? ex.getMessage() : "";

        if (primaryCode == SQLITE_CONSTRAINT || msg.contains("SQLITE_CONSTRAINT")) {
            if (msg.contains("UNIQUE") || msg.contains("PRIMARYKEY")) {
                return new DuplicateKeyException(buildMessage(task, msg), ex);
            }
            return new DataIntegrityViolationException(buildMessage(task, msg), ex);
        }

        if (primaryCode == SQLITE_BUSY || primaryCode == SQLITE_LOCKED
                || msg.contains("SQLITE_BUSY") || msg.contains("SQLITE_LOCKED")) {
            return new CannotAcquireLockException(buildMessage(task, msg), ex);
        }

        return fallback.translate(task, sql, ex);
    }

    private static String buildMessage(String task, String detail) {
        return task + ": " + detail;
    }
}
