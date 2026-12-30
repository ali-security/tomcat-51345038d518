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
package org.apache.coyote.http2;

import java.io.IOException;
import java.net.SocketTimeoutException;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests for the HTTP/2 "MadeYouReset" attack (CVE-2025-48989). Rather than
 * resetting streams itself (which is limited by the rapid reset protection) the
 * client sends frames that are invalid for a stream so that it is the server
 * that resets the stream. Resets sent by the server must increase the overhead
 * count in the same way as resets received from the client.
 */
public class TestHttp2MadeYouReset extends Http2TestBase {

    private static final String SERVER_RESET = "-RST-[" + Http2Error.PROTOCOL_ERROR.getCode() + "]";


    @Test
    public void testZeroWindowUpdateResetOverheadLimits() throws Exception {
        doTestServerResetOverheadLimits(ResetTrigger.ZERO_WINDOW_UPDATE);
    }


    @Test
    public void testPrioritySelfDependencyResetOverheadLimits() throws Exception {
        doTestServerResetOverheadLimits(ResetTrigger.PRIORITY_SELF_DEPENDENCY);
    }


    @Test
    public void testServerResetsBelowOverheadLimit() throws Exception {
        http2Connect();

        sendSimpleGetRequest(3);
        readSimpleGetResponse();
        Assert.assertEquals(getSimpleResponseTrace(3), output.getTrace());
        output.clearTrace();

        // Server sent reset
        sendResetTrigger(ResetTrigger.ZERO_WINDOW_UPDATE, 5);
        parser.readFrame(true);
        Assert.assertEquals("5" + SERVER_RESET + "\n", output.getTrace());
        output.clearTrace();

        sendSimpleGetRequest(7);
        readSimpleGetResponse();
        Assert.assertEquals(getSimpleResponseTrace(7), output.getTrace());
        output.clearTrace();

        // Server sent reset
        sendResetTrigger(ResetTrigger.PRIORITY_SELF_DEPENDENCY, 9);
        parser.readFrame(true);
        Assert.assertEquals("9" + SERVER_RESET + "\n", output.getTrace());
        output.clearTrace();

        sendSimpleGetRequest(11);
        readSimpleGetResponse();
        Assert.assertEquals(getSimpleResponseTrace(11), output.getTrace());
        output.clearTrace();

        // A small number of server sent resets mixed with normal traffic must
        // not close the connection
        sendPing();
        parser.readFrame(true);
        Assert.assertEquals("0-Ping-Ack-[0,0,0,0,0,0,0,0]\n", output.getTrace());
    }


    private void doTestServerResetOverheadLimits(ResetTrigger trigger) throws Exception {
        http2Connect();

        // Open a stream and immediately trick the server into resetting it,
        // repeatedly. The client never sends a RST_STREAM frame.
        int serverResets = 0;
        for (int i = 0; i < 100; i++) {
            int streamId = 3 + (2 * i);
            try {
                sendSimpleGetRequest(streamId);
                sendResetTrigger(trigger, streamId);
                sendPing();
                // Read until the Ping-Ack (connection still open) or a Goaway
                while (true) {
                    parser.readFrame(true);
                    String trace = output.getTrace();
                    if (trace.contains("0-Goaway-[")) {
                        Assert.assertTrue(trace, trace.contains(
                                "-[" + Http2Error.ENHANCE_YOUR_CALM.getCode() + "]-[Connection ["));
                        // Test passed
                        return;
                    } else if (trace.contains("0-Ping-Ack-")) {
                        // The server must have reset the stream before it
                        // acknowledged the ping
                        Assert.assertTrue(trace, ("\n" + trace).contains("\n" + streamId + SERVER_RESET + "\n"));
                        serverResets++;
                        output.clearTrace();
                        break;
                    }
                }
            } catch (SocketTimeoutException ste) {
                // The server stopped responding without closing the connection
                throw ste;
            } catch (IOException ioe) {
                // Server closed connection before client has a chance to read
                // the Goaway frame. Treat this as a pass.
                return;
            }
        }

        // Test failed
        Assert.fail("Connection not closed down after [" + serverResets + "] server sent resets");
    }


    private void sendResetTrigger(ResetTrigger trigger, int streamId) throws IOException {
        switch (trigger) {
        case ZERO_WINDOW_UPDATE: {
            // A zero increment is a stream error for a stream window update
            sendWindowUpdate(streamId, 0);
            break;
        }
        case PRIORITY_SELF_DEPENDENCY: {
            // A stream may not depend on itself
            sendPriority(streamId, streamId, 15);
            break;
        }
        }
    }


    private enum ResetTrigger {
        ZERO_WINDOW_UPDATE,
        PRIORITY_SELF_DEPENDENCY
    }
}
