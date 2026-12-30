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
package org.apache.catalina.authenticator.jaspic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import javax.security.auth.message.config.AuthConfigProvider;
import javax.security.auth.message.config.ServerAuthConfig;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.authenticator.AuthenticatorBase;
import org.apache.catalina.authenticator.BasicAuthenticator;

/*
 * A single SimpleAuthConfigProvider is registered for every web application
 * (appContext == null). The ServerAuthConfig it returns must be specific to the
 * web application that asked for it - it must not be shared across web
 * applications.
 */
public class TestSimpleAuthConfigProvider {

    private static final Map<String,String> CONFIG_PROPERTIES;
    static {
        CONFIG_PROPERTIES = new HashMap<>();
        CONFIG_PROPERTIES.put("org.apache.catalina.authenticator.jaspic.ServerAuthModule.1",
                TesterServerAuthModuleA.class.getName());
    }


    @Test
    public void testServerAuthConfigNotSharedAcrossContexts() throws Exception {
        SimpleAuthConfigProvider provider = new SimpleAuthConfigProvider(CONFIG_PROPERTIES, null);

        ServerAuthConfig configA = provider.getServerAuthConfig("HttpServlet", "localhost /a", null);
        ServerAuthConfig configB = provider.getServerAuthConfig("HttpServlet", "localhost /b", null);

        Assert.assertEquals("localhost /a", configA.getAppContext());
        Assert.assertEquals("localhost /b", configB.getAppContext());
        Assert.assertNotSame(configA, configB);
    }


    @Test
    public void testAuthenticatorUsesOwnAppContext() throws Exception {
        SimpleAuthConfigProvider provider = new SimpleAuthConfigProvider(CONFIG_PROPERTIES, null);

        ServerAuthConfig configA = createServerAuthConfig(new BasicAuthenticator(), "localhost /a", provider);
        ServerAuthConfig configB = createServerAuthConfig(new BasicAuthenticator(), "localhost /b", provider);

        Assert.assertEquals("localhost /a", configA.getAppContext());
        Assert.assertEquals("localhost /b", configB.getAppContext());
    }


    private static ServerAuthConfig createServerAuthConfig(AuthenticatorBase authenticator, String appContextID,
            SimpleAuthConfigProvider provider) throws Exception {
        Field f = AuthenticatorBase.class.getDeclaredField("jaspicAppContextID");
        f.setAccessible(true);
        f.set(authenticator, appContextID);
        Method m = AuthenticatorBase.class.getDeclaredMethod("createServerAuthConfig", AuthConfigProvider.class);
        m.setAccessible(true);
        return (ServerAuthConfig) m.invoke(authenticator, provider);
    }
}
