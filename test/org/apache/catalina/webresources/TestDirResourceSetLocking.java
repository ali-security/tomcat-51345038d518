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
package org.apache.catalina.webresources;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import org.apache.catalina.WebResource;
import org.apache.catalina.WebResourceLockSet.ResourceLock;
import org.apache.catalina.startup.ExpandWar;

/*
 * Concurrent reads and writes/deletes of the same path (including paths that
 * differ only by case) must be serialised so that a FileResource can not be
 * constructed from a partially written / deleted file (CVE-2024-50379).
 */
public class TestDirResourceSetLocking {

    private Path tempDir;
    private DirResourceSet resourceSet;

    @Before
    public void setUp() throws IOException {
        tempDir = Files.createTempDirectory("test-locking", new FileAttribute[0]);
        File f = new File(tempDir.toFile(), "test.txt");
        Files.write(f.toPath(), "original".getBytes(StandardCharsets.ISO_8859_1));

        TesterWebResourceRoot root = new TesterWebResourceRoot();
        resourceSet = new DirResourceSet(root, "/", tempDir.toFile().getAbsolutePath(), "/");
        resourceSet.setReadOnly(false);
        root.setMainResources(resourceSet);
    }


    @After
    public void tearDown() {
        ExpandWar.delete(tempDir.toFile());
    }


    @Test
    public void testWriteBlockedByReadLockDifferentCase() throws Exception {
        ResourceLock readLock = resourceSet.lockForRead("/TEST.txt");
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean written = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            written.set(resourceSet.write("/test.txt",
                    new ByteArrayInputStream("updated".getBytes(StandardCharsets.ISO_8859_1)), true));
            done.countDown();
        });
        try {
            t.start();
            Assert.assertFalse("Write completed while a read lock was held on the same path",
                    done.await(1, TimeUnit.SECONDS));
        } finally {
            resourceSet.unlockForRead(readLock);
        }
        Assert.assertTrue(done.await(10, TimeUnit.SECONDS));
        Assert.assertTrue(written.get());
    }


    @Test
    public void testDeleteBlockedByReadLock() throws Exception {
        final WebResource resource = resourceSet.getResource("/test.txt");
        Assert.assertTrue(resource.exists());

        ResourceLock readLock = resourceSet.lockForRead("/test.txt");
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean deleted = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            deleted.set(resource.delete());
            done.countDown();
        });
        try {
            t.start();
            Assert.assertFalse("Delete completed while a read lock was held on the same path",
                    done.await(1, TimeUnit.SECONDS));
        } finally {
            resourceSet.unlockForRead(readLock);
        }
        Assert.assertTrue(done.await(10, TimeUnit.SECONDS));
        Assert.assertTrue(deleted.get());
        Assert.assertFalse(resourceSet.getResource("/test.txt").exists());
    }


    @Test
    public void testLockSharedAcrossCase() {
        ResourceLock lock1 = resourceSet.lockForRead("/Test.TXT");
        ResourceLock lock2 = resourceSet.lockForRead("/test.txt");
        try {
            Assert.assertSame(lock1, lock2);
        } finally {
            resourceSet.unlockForRead(lock2);
            resourceSet.unlockForRead(lock1);
        }
    }
}
