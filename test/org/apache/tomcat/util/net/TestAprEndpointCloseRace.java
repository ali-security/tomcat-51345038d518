/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.tomcat.util.net;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.Assert;
import org.junit.Test;

/*
 * White-box tests that closing an APR socket wrapper and reading the socket's
 * address details from it are serialised on the socket wrapper's monitor (the
 * lock socket processing holds while using the socket) so the native socket
 * can't be closed while another thread is using it. The wrapper is marked as
 * closed before the test so no native code is ever called.
 */
public class TestAprEndpointCloseRace {

    @Test
    public void testClose() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.close();
            }
        });
    }


    @Test
    public void testPopulateRemoteAddr() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateRemoteAddr();
            }
        });
    }


    @Test
    public void testPopulateRemoteHost() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateRemoteHost();
            }
        });
    }


    @Test
    public void testPopulateRemotePort() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateRemotePort();
            }
        });
    }


    @Test
    public void testPopulateLocalName() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateLocalName();
            }
        });
    }


    @Test
    public void testPopulateLocalAddr() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateLocalAddr();
            }
        });
    }


    @Test
    public void testPopulateLocalPort() throws Exception {
        doTest(new Action() {
            @Override
            public void run(AprEndpoint.AprSocketWrapper wrapper) {
                wrapper.populateLocalPort();
            }
        });
    }


    private void doTest(final Action action) throws Exception {
        AprEndpoint endpoint = new AprEndpoint();
        final AprEndpoint.AprSocketWrapper wrapper =
                new AprEndpoint.AprSocketWrapper(Long.valueOf(1), endpoint);
        // Never reach native code
        wrapper.closed.set(true);

        final CountDownLatch finished = new CountDownLatch(1);
        Thread worker = new Thread() {
            @Override
            public void run() {
                action.run(wrapper);
                finished.countDown();
            }
        };

        synchronized (wrapper) {
            worker.start();
            // The worker must wait for the lock held by this thread
            Assert.assertFalse(finished.await(500, TimeUnit.MILLISECONDS));
            Assert.assertEquals(Thread.State.BLOCKED, worker.getState());
        }

        Assert.assertTrue(finished.await(5, TimeUnit.SECONDS));
        worker.join(5000);
    }


    private interface Action {
        void run(AprEndpoint.AprSocketWrapper wrapper);
    }
}
