/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.sqlite.db;

import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;

import com.minres.scviewer.database.IWaveformDb;

public class SQLiteDatabase implements IDatabase {

	protected String dbFileName;
	
	protected HashMap<String, Object> props;
	
    static {
        try {
        	URL dbUrl = SQLiteDatabase.class.getResource("/sqlite-jdbc-3.8.7.jar");
        	ClassLoader loader = URLClassLoader.newInstance(
        		    new URL[] { dbUrl },
        		    SQLiteDatabase.class.getClassLoader()
        		);
        		Class.forName("org.sqlite.JDBC", true, loader);
        } catch (ClassNotFoundException e) {
			e.printStackTrace();
		}
    }
    
	public SQLiteDatabase(String dbFileName) {
		super();
		this.dbFileName = dbFileName;
		props = new HashMap<String, Object>();
	}

	@Override
	public Connection createConnection() throws SQLException {
        // create a database connection and return it
		return DriverManager.getConnection(getConnectionUrl() );
	}

	@Override
	public String getConnectionUrl() {
        // now we set up a set of fairly basic string variables to use in the body of the code proper
        String sJdbc = "jdbc:sqlite";
        String sDbUrl = sJdbc + ":" + dbFileName;
        // which will produce a legitimate Url for SqlLite JDBC :
        // jdbc:sqlite:hello.db
		return sDbUrl;
	}

	@Override
	public void close(ResultSet resultSet, Statement statement, Connection connection) {
		closeResources(resultSet, statement, connection);
	}

	@Override
	public void close(PreparedStatement preparedStatement, Connection connection) {
		closeResources(preparedStatement, connection);
	}

	private void closeResources(AutoCloseable... resources) {
		for (AutoCloseable resource : resources) {
			if (resource == null) continue;
			try { resource.close(); }
			catch (Exception e) {
				System.getLogger(SQLiteDatabase.class.getName()).log(System.Logger.Level.WARNING,
						"Cannot close SQLite resource", e);
			}
		}
	}

	@Override
	public void setData(String name, Object value){
		props.put(name, value);
	}
	
	@Override
	public Object getData(String name){
		return props.get(name);
	}

	@Override
	public IWaveformDb getWaveformDb() {
		return null;
	}

}
