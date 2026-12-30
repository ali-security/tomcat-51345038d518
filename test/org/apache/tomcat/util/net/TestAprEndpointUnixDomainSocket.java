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
package org.apache.tomcat.util.net;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import org.apache.catalina.LifecycleState;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.core.AprLifecycleListener;
import org.apache.catalina.startup.ExpandWar;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.jni.Library;

/*
 * The parent directory of an APR Unix Domain Socket must be created with, or
 * checked for, restrictive permissions before the socket is created
 * (CVE-2026-80353).
 */
public class TestAprEndpointUnixDomainSocket extends TomcatBaseTest {

    private Path tempDir;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        tempDir = Files.createTempDirectory("test-apr-uds", new FileAttribute[0]);
    }


    @After
    @Override
    public void tearDown() throws Exception {
        try {
            super.tearDown();
        } finally {
            if (tempDir != null) {
                ExpandWar.delete(tempDir.toFile());
            }
        }
    }


    private Connector getAprConnector() {
        Tomcat tomcat = getTomcatInstance();
        Connector c = tomcat.getConnector();
        Assume.assumeTrue("APR connector required for this test",
                c.getProtocolHandlerClassName().contains("Apr"));
        AprLifecycleListener listener = new AprLifecycleListener();
        Assume.assumeTrue("APR must be available", AprLifecycleListener.isAprAvailable());
        Assume.assumeTrue("APR Unix domain sockets must be supported", Library.APR_HAVE_UNIX);
        Assume.assumeTrue("POSIX file system required",
                tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Assert.assertNotNull(listener);
        return c;
    }


    @Test
    public void testMissingParentCreatedWithDerivedPermissions() throws Exception {
        Connector c = getAprConnector();
        Path parent = tempDir.resolve("a").resolve("b");
        Path socket = parent.resolve("tomcat.sock");
        Assert.assertTrue(c.setProperty("unixDomainSocketPath", socket.toString()));
        Assert.assertTrue(c.setProperty("unixDomainSocketPathPermissions", "rw-rw----"));

        getTomcatInstance().start();

        Assert.assertTrue(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS));
        Assert.assertEquals(PosixFilePermissions.fromString("rwxr-x---"),
                Files.getPosixFilePermissions(parent, LinkOption.NOFOLLOW_LINKS));
        Assert.assertTrue(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }


    @Test
    public void testExistingParentWithLaxPermissionsRejected() throws Exception {
        Connector c = getAprConnector();
        Path parent = tempDir.resolve("lax");
        Files.createDirectory(parent);
        Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwxrwxrwx"));
        Path socket = parent.resolve("tomcat.sock");
        Assert.assertTrue(c.setProperty("unixDomainSocketPath", socket.toString()));
        Assert.assertTrue(c.setProperty("unixDomainSocketPathPermissions", "rw-------"));

        // Let Tomcat start with the failed connector so the test can check it
        c.setThrowOnFailure(false);
        getTomcatInstance().start();

        Assert.assertEquals("The connector should fail when the parent directory has lax permissions",
                LifecycleState.FAILED, c.getState());
        Assert.assertFalse(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }
}
