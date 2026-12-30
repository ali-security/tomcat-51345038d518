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
import java.nio.ByteBuffer;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

/*
 * A stream that is reset by the server must be removed from the count of
 * active streams, else the connection is never closed by the keep-alive
 * timeout (CVE-2024-34750).
 */
public class TestHttp2ActiveStreamCount extends Http2TestBase {

    @Test
    public void testKeepAliveAfterStreamResetForTrailerLimit() throws Exception {
        // Async I/O closes idle connections via the read timeout path
        Assume.assumeFalse(useAsyncIO);

        enableHttp2();

        http2Protocol.setAllowedTrailerHeaders(TRAILER_HEADER_NAME);
        // No trailer headers allowed so sending one resets the stream
        http2Protocol.setMaxTrailerCount(0);
        // Disable overhead protection for window update as it breaks some tests
        http2Protocol.setOverheadWindowUpdateThreshold(0);
        http2Protocol.setKeepAliveTimeout(2000);

        configureAndStartWebApplication();
        openClientConnection();
        doHttpUpgrade();
        sendClientPreface();
        validateHttp2InitialResponse();

        byte[] headersFrameHeader = new byte[9];
        ByteBuffer headersPayload = ByteBuffer.allocate(128);
        byte[] dataFrameHeader = new byte[9];
        ByteBuffer dataPayload = ByteBuffer.allocate(256);
        byte[] trailerFrameHeader = new byte[9];
        ByteBuffer trailerPayload = ByteBuffer.allocate(256);

        buildPostRequest(headersFrameHeader, headersPayload, false, dataFrameHeader, dataPayload,
                null, trailerFrameHeader, trailerPayload, 3);

        writeFrame(headersFrameHeader, headersPayload);
        writeFrame(dataFrameHeader, dataPayload);
        writeFrame(trailerFrameHeader, trailerPayload);

        // The server should close the idle connection once the keep-alive
        // timeout expires. If the reset stream is still counted as active, the
        // connection stays open until the client read timeout (30s).
        long start = System.nanoTime();
        IOException ioe = null;
        try {
            while (!output.getTrace().contains("Goaway")) {
                parser.readFrame(true);
            }
        } catch (IOException e) {
            ioe = e;
        }
        long elapsedMillis = (System.nanoTime() - start) / 1000000;

        Assert.assertFalse("Connection was not closed by the keep-alive timeout",
                ioe instanceof SocketTimeoutException);
        Assert.assertTrue("Connection took [" + elapsedMillis + "]ms to close",
                elapsedMillis < 20000);
        Assert.assertTrue(output.getTrace(), output.getTrace().contains("3-RST-[11]"));
    }
}
