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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import org.apache.catalina.startup.ExpandWar;
import org.apache.tomcat.util.compat.JreCompat;

/*
 * The parent directory of a Unix Domain Socket must be created with, or
 * checked for, restrictive permissions before the socket is created
 * (CVE-2026-65183).
 */
public class TestNioEndpointUnixDomainSocket {

    private Path tempDir;
    private NioEndpoint endpoint;

    @Before
    public void setUp() throws IOException {
        Assume.assumeTrue("Unix domain sockets require Java 16+", JreCompat.isJre16Available());
        tempDir = Files.createTempDirectory("test-uds", new FileAttribute[0]);
        Assume.assumeTrue("POSIX file system required",
                tempDir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        endpoint = new NioEndpoint();
    }


    @After
    public void tearDown() throws Exception {
        if (endpoint != null) {
            try {
                endpoint.unbind();
            } catch (Exception e) {
                // Ignore
            }
        }
        if (tempDir != null) {
            ExpandWar.delete(tempDir.toFile());
        }
    }


    @Test
    public void testMissingParentCreatedWithDerivedPermissions() throws Exception {
        Path parent = tempDir.resolve("a").resolve("b");
        Path socket = parent.resolve("tomcat.sock");
        endpoint.setUnixDomainSocketPath(socket.toString());
        endpoint.setUnixDomainSocketPathPermissions("rw-rw----");

        endpoint.bind();

        Assert.assertTrue(Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS));
        Assert.assertEquals(PosixFilePermissions.fromString("rwxr-x---"),
                Files.getPosixFilePermissions(parent, LinkOption.NOFOLLOW_LINKS));
        Assert.assertTrue(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }


    @Test
    public void testMissingParentCreatedWithExplicitPermissions() throws Exception {
        Path parent = tempDir.resolve("c");
        Path socket = parent.resolve("tomcat.sock");
        endpoint.setUnixDomainSocketPath(socket.toString());
        endpoint.setUnixDomainSocketParentPermissions("rwx------");

        endpoint.bind();

        Assert.assertEquals(PosixFilePermissions.fromString("rwx------"),
                Files.getPosixFilePermissions(parent, LinkOption.NOFOLLOW_LINKS));
        Assert.assertTrue(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }


    @Test
    public void testExistingParentWithLaxPermissionsRejected() throws Exception {
        Path parent = tempDir.resolve("lax");
        Files.createDirectory(parent);
        Set<PosixFilePermission> lax = PosixFilePermissions.fromString("rwxrwxrwx");
        Files.setPosixFilePermissions(parent, lax);
        Path socket = parent.resolve("tomcat.sock");
        endpoint.setUnixDomainSocketPath(socket.toString());
        endpoint.setUnixDomainSocketPathPermissions("rw-------");

        try {
            endpoint.bind();
            Assert.fail("Bind should fail when the parent directory has lax permissions");
        } catch (IllegalStateException expected) {
            // Expected
        }
        Assert.assertFalse(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }


    @Test
    public void testExistingParentWithRestrictivePermissionsAccepted() throws Exception {
        Path parent = tempDir.resolve("ok");
        Files.createDirectory(parent);
        Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwx------"));
        Path socket = parent.resolve("tomcat.sock");
        endpoint.setUnixDomainSocketPath(socket.toString());
        endpoint.setUnixDomainSocketPathPermissions("rw-rw----");

        endpoint.bind();

        Assert.assertTrue(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }


    @Test
    public void testExistingParentWithUnexpectedOwnerRejected() throws Exception {
        Path parent = tempDir.resolve("owner");
        Files.createDirectory(parent);
        Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwx------"));
        String realOwner = Files.getOwner(parent, LinkOption.NOFOLLOW_LINKS).getName();
        Path socket = parent.resolve("tomcat.sock");
        endpoint.setUnixDomainSocketPath(socket.toString());
        endpoint.setUnixDomainSocketParentPermissions("rwx------");
        endpoint.setUnixDomainSocketParentOwner(realOwner + "-other");

        String userName = System.getProperty("user.name");
        try {
            // Owner is neither the expected owner nor the current user
            System.setProperty("user.name", realOwner + "-someone-else");
            endpoint.bind();
            Assert.fail("Bind should fail when the parent directory has an unexpected owner");
        } catch (IllegalStateException expected) {
            // Expected
        } finally {
            System.setProperty("user.name", userName);
        }
        Assert.assertFalse(Files.exists(socket, LinkOption.NOFOLLOW_LINKS));
    }
}
