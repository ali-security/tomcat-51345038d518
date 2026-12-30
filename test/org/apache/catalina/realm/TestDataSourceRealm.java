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

import java.security.Principal;
import java.sql.Connection;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;

/*
 * A database failure, or a user that does not exist, must never result in a
 * (partially populated) Principal.
 */
public class TestDataSourceRealm extends TomcatBaseTest {

    private static class TesterDataSourceRealm extends DataSourceRealm {
        private final TesterRealmDatabase database;
        private volatile boolean connectionAvailable = true;

        TesterDataSourceRealm(TesterRealmDatabase database) {
            this.database = database;
        }

        @Override
        protected Connection open() {
            if (connectionAvailable) {
                return database.getConnection();
            }
            return null;
        }
    }


    private TesterDataSourceRealm createRealm(TesterRealmDatabase database, boolean roleStore) throws Exception {
        TesterDataSourceRealm realm = new TesterDataSourceRealm(database);
        realm.setUserTable(TesterRealmDatabase.USER_TABLE);
        realm.setUserNameCol(TesterRealmDatabase.USER_NAME_COL);
        realm.setUserCredCol(TesterRealmDatabase.USER_CRED_COL);
        if (roleStore) {
            realm.setUserRoleTable(TesterRealmDatabase.USER_ROLE_TABLE);
            realm.setRoleNameCol(TesterRealmDatabase.ROLE_NAME_COL);
        }

        Tomcat tomcat = getTomcatInstance();
        Context ctx = tomcat.addContext("", null);
        ctx.setRealm(realm);
        tomcat.start();
        return realm;
    }


    private static TesterRealmDatabase createDatabase() {
        TesterRealmDatabase database = new TesterRealmDatabase();
        database.addUser("tomcat", "password", "admin", "user");
        database.addUser("random", "password");
        return database;
    }


    @Test
    public void testAuthenticate() throws Exception {
        TesterDataSourceRealm realm = createRealm(createDatabase(), true);

        Assert.assertNull(realm.authenticate("tomcat", "wrong"));
        Assert.assertNull(realm.authenticate("nobody", "password"));

        Principal p = realm.authenticate("tomcat", "password");
        Assert.assertTrue(p instanceof GenericPrincipal);
        Assert.assertEquals(2, ((GenericPrincipal) p).getRoles().length);
    }


    @Test
    public void testAuthenticateRoleLookupFailure() throws Exception {
        TesterRealmDatabase database = createDatabase();
        TesterDataSourceRealm realm = createRealm(database, true);
        database.setFailRoleLookup(true);

        Assert.assertNull(realm.authenticate("tomcat", "password"));
    }


    @Test
    public void testGetPrincipal() throws Exception {
        TesterRealmDatabase database = createDatabase();
        TesterDataSourceRealm realm = createRealm(database, true);

        // Unknown user
        Assert.assertNull(realm.getPrincipal("nobody"));

        Principal p = realm.getPrincipal("tomcat");
        Assert.assertTrue(p instanceof GenericPrincipal);
        Assert.assertEquals(2, ((GenericPrincipal) p).getRoles().length);

        p = realm.getPrincipal("random");
        Assert.assertTrue(p instanceof GenericPrincipal);
        Assert.assertEquals(0, ((GenericPrincipal) p).getRoles().length);

        // Role lookup failure
        database.setFailRoleLookup(true);
        Assert.assertNull(realm.getPrincipal("tomcat"));

        // Database unavailable
        database.setFailRoleLookup(false);
        realm.connectionAvailable = false;
        Assert.assertNull(realm.getPrincipal("tomcat"));
    }


    @Test
    public void testNoRoleStore() throws Exception {
        TesterDataSourceRealm realm = createRealm(createDatabase(), false);

        // Default (strict) all roles mode with no role store must still
        // authenticate valid users, with an empty role list
        Assert.assertNull(realm.authenticate("tomcat", "wrong"));

        Principal p = realm.authenticate("tomcat", "password");
        Assert.assertTrue(p instanceof GenericPrincipal);
        Assert.assertEquals(0, ((GenericPrincipal) p).getRoles().length);

        p = realm.getPrincipal("tomcat");
        Assert.assertTrue(p instanceof GenericPrincipal);
        Assert.assertEquals(0, ((GenericPrincipal) p).getRoles().length);

        List<String> roles = realm.getRoles("tomcat");
        Assert.assertNotNull(roles);
        Assert.assertEquals(0, roles.size());

        Assert.assertNull(realm.getPrincipal("nobody"));
    }
}
