/**
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.catalina.realm;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Minimal in-memory stand-in for the user / role tables used by the database
 * backed realms. Only the JDBC calls those realms make are implemented.
 */
public class TesterRealmDatabase {

    public static final String USER_TABLE = "users";
    public static final String USER_NAME_COL = "user_name";
    public static final String USER_CRED_COL = "user_pass";
    public static final String USER_ROLE_TABLE = "user_roles";
    public static final String ROLE_NAME_COL = "role_name";

    private final Map<String,String> users = new HashMap<>();
    private final Map<String,List<String>> roles = new HashMap<>();
    private volatile boolean failRoleLookup = false;


    public void addUser(String username, String password, String... userRoles) {
        users.put(username, password);
        List<String> list = new ArrayList<>();
        Collections.addAll(list, userRoles);
        roles.put(username, list);
    }


    public void setFailRoleLookup(boolean failRoleLookup) {
        this.failRoleLookup = failRoleLookup;
    }


    public Connection getConnection() {
        return (Connection) Proxy.newProxyInstance(TesterRealmDatabase.class.getClassLoader(),
                new Class<?>[] { Connection.class }, new ConnectionHandler());
    }


    private List<String> query(String sql, String username) throws SQLException {
        if (sql.contains(USER_ROLE_TABLE)) {
            if (failRoleLookup) {
                throw new SQLException("Simulated role lookup failure");
            }
            List<String> result = roles.get(username);
            return result == null ? Collections.<String>emptyList() : result;
        } else if (sql.contains(USER_TABLE)) {
            String password = users.get(username);
            return password == null ? Collections.<String>emptyList() : Collections.singletonList(password);
        }
        throw new SQLException("Unexpected SQL [" + sql + "]");
    }


    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return Boolean.FALSE;
        } else if (type == int.class) {
            return Integer.valueOf(0);
        } else if (type == long.class) {
            return Long.valueOf(0);
        }
        return null;
    }


    private class ConnectionHandler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("prepareStatement".equals(method.getName())) {
                return Proxy.newProxyInstance(TesterRealmDatabase.class.getClassLoader(),
                        new Class<?>[] { PreparedStatement.class }, new StatementHandler((String) args[0]));
            }
            return defaultValue(method.getReturnType());
        }
    }


    private class StatementHandler implements InvocationHandler {
        private final String sql;
        private String parameter;

        StatementHandler(String sql) {
            this.sql = sql;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("setString".equals(method.getName())) {
                parameter = (String) args[1];
                return null;
            } else if ("executeQuery".equals(method.getName())) {
                return Proxy.newProxyInstance(TesterRealmDatabase.class.getClassLoader(),
                        new Class<?>[] { ResultSet.class }, new ResultSetHandler(query(sql, parameter)));
            }
            return defaultValue(method.getReturnType());
        }
    }


    private static class ResultSetHandler implements InvocationHandler {
        private final Iterator<String> rows;
        private String current;

        ResultSetHandler(List<String> rows) {
            this.rows = rows.iterator();
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("next".equals(method.getName())) {
                if (rows.hasNext()) {
                    current = rows.next();
                    return Boolean.TRUE;
                }
                return Boolean.FALSE;
            } else if ("getString".equals(method.getName())) {
                return current;
            }
            return defaultValue(method.getReturnType());
        }
    }
}
