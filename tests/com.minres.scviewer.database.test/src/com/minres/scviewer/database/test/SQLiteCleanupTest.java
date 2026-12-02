/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.test;

import static org.junit.Assert.*;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.*;
import org.junit.Test;
import com.minres.scviewer.database.sqlite.db.*;
import com.minres.scviewer.database.sqlite.tables.ScvStream;

public class SQLiteCleanupTest {
    private final List<String> closed = new ArrayList<>();
    private final SQLException queryFailure = new SQLException("query failed");
    private final SQLException resultCloseFailure = new SQLException("result close failed");
    private final SQLException statementCloseFailure = new SQLException("statement close failed");
    private boolean failQuery;
    private <T> T resource(Class<T> type, String name) {
        return type.cast(Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "close":
                    closed.add(name);
                    if (name.equals("result")) throw resultCloseFailure;
                    if (name.equals("statement")) throw statementCloseFailure;
                    return null;
                case "createStatement": return resource(Statement.class, "statement");
                case "prepareStatement": return resource(PreparedStatement.class, "statement");
                case "executeQuery":
                    if (failQuery) throw queryFailure;
                    return resource(ResultSet.class, "result");
                case "executeBatch": throw queryFailure;
                case "next": return false;
                default: return null;
            }
        }));
    }
    private SQLiteDatabase database() {
        return new SQLiteDatabase("unused") {
            @Override public Connection createConnection() { return resource(Connection.class, "connection"); }
        };
    }
    @Test public void selectClosesRemainingResourcesWhenResultCloseFails() throws Exception {
        try { new SQLiteDatabaseSelectHandler<>(ScvStream.class, database()).selectObjects(); fail(); }
        catch (SQLException expected) {
            assertSame(resultCloseFailure, expected);
            assertArrayEquals(new Throwable[]{statementCloseFailure}, expected.getSuppressed());
        }
        assertEquals(List.of("result", "statement", "connection"), closed);
    }
    @Test public void failedQueryPreservesItsCauseAndClosesConnection() throws Exception {
        failQuery = true;
        try { new SQLiteDatabaseSelectHandler<>(ScvStream.class, database()).selectObjects(); fail(); }
        catch (SQLException expected) {
            assertSame(queryFailure, expected);
            assertArrayEquals(new Throwable[]{statementCloseFailure}, expected.getSuppressed());
        }
        assertEquals(List.of("statement", "connection"), closed);
    }
    @Test public void failedInsertPreservesItsCauseAndClosesConnection() throws Exception {
        try { new SQLiteDatabaseInsertHandler<>(ScvStream.class, database()).insertObjects(List.of()); fail(); }
        catch (SQLException expected) {
            assertSame(queryFailure, expected);
            assertArrayEquals(new Throwable[]{statementCloseFailure}, expected.getSuppressed());
        }
        assertEquals(List.of("statement", "connection"), closed);
    }
    @Test public void compatibilityCleanupClosesAllResourcesAndAcceptsNulls() {
        database().close(resource(ResultSet.class, "result"), resource(Statement.class, "statement"), resource(Connection.class, "connection"));
        assertEquals(List.of("result", "statement", "connection"), closed);
        database().close((PreparedStatement)null, null);
    }
}
