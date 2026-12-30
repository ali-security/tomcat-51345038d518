/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.catalina.authenticator;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import javax.security.auth.Subject;
import javax.security.auth.callback.CallbackHandler;
import javax.security.auth.message.AuthException;
import javax.security.auth.message.AuthStatus;
import javax.security.auth.message.MessageInfo;
import javax.security.auth.message.MessagePolicy;
import javax.security.auth.message.config.AuthConfigFactory;
import javax.security.auth.message.module.ServerAuthModule;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.authenticator.jaspic.SimpleAuthConfigProvider;
import org.apache.catalina.realm.GenericPrincipal;
import org.apache.catalina.startup.TesterMapRealm;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.util.descriptor.web.LoginConfig;

/*
 * If serverAuthContext.secureResponse() fails with an AuthException during a
 * programmatic HttpServletRequest.authenticate() call, authenticate() must
 * report failure and the response must be an internal server error (500).
 */
public class TestJaspicSecureResponseAuthException extends TomcatBaseTest {

    @Test
    public void testSecureResponseThrowsAuthException() throws Exception {
        Tomcat tomcat = getTomcatInstance();

        // No file system docBase required
        Context ctx = tomcat.addContext("", null);
        Tomcat.addServlet(ctx, "servlet", new AuthenticateServlet());
        ctx.addServletMappingDecoded("/*", "servlet");

        ctx.setRealm(new TesterMapRealm());
        ctx.setLoginConfig(new LoginConfig("BASIC", null, null, null));
        ctx.getPipeline().addValve(new BasicAuthenticator());

        Map<String,String> properties = new HashMap<>();
        properties.put("org.apache.catalina.authenticator.jaspic.ServerAuthModule.1",
                SecureResponseThrowingServerAuthModule.class.getName());
        AuthConfigFactory factory = AuthConfigFactory.getFactory();
        String registrationId = factory.registerConfigProvider(
                new SimpleAuthConfigProvider(properties, null), "HttpServlet", null, "Test");

        try {
            tomcat.start();

            ByteChunk bc = new ByteChunk();
            int rc = getUrl("http://localhost:" + getPort() + "/test", bc, null);

            Assert.assertTrue("secureResponse() was not called",
                    SecureResponseThrowingServerAuthModule.secureResponseCalled);
            Assert.assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, rc);
            Assert.assertFalse("authenticate() reported success", AuthenticateServlet.authenticated);
            Assert.assertTrue(bc.getLength() == 0 || !bc.toString().contains("OK"));
        } finally {
            factory.removeRegistration(registrationId);
        }
    }


    private static class AuthenticateServlet extends HttpServlet {

        private static final long serialVersionUID = 1L;

        static volatile boolean authenticated = false;

        @Override
        protected void doGet(HttpServletRequest req, HttpServletResponse resp)
                throws ServletException, IOException {
            authenticated = req.authenticate(resp);
            if (authenticated) {
                resp.setContentType("text/plain");
                resp.getWriter().print("OK");
            }
        }
    }


    public static class SecureResponseThrowingServerAuthModule implements ServerAuthModule {

        static volatile boolean secureResponseCalled = false;

        @Override
        public AuthStatus validateRequest(MessageInfo messageInfo, Subject clientSubject,
                Subject serviceSubject) throws AuthException {
            clientSubject.getPrivateCredentials().add(
                    new GenericPrincipal("user", null, Arrays.asList("role")));
            return AuthStatus.SUCCESS;
        }

        @Override
        public AuthStatus secureResponse(MessageInfo messageInfo, Subject serviceSubject)
                throws AuthException {
            secureResponseCalled = true;
            throw new AuthException("Deliberate failure");
        }

        @Override
        public void cleanSubject(MessageInfo messageInfo, Subject subject) throws AuthException {
            // NO-OP
        }

        @Override
        public void initialize(MessagePolicy requestPolicy, MessagePolicy responsePolicy,
                CallbackHandler handler, @SuppressWarnings("rawtypes") Map options)
                        throws AuthException {
            // NO-OP
        }

        @SuppressWarnings("rawtypes")
        @Override
        public Class[] getSupportedMessageTypes() {
            return null;
        }
    }
}
