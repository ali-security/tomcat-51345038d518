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
package org.apache.coyote.http2;

import java.lang.reflect.Proxy;

import org.junit.Assert;
import org.junit.Test;

/*
 * Frames with several errors must report the most serious one: a connection
 * error must not be masked by a stream error for an unexpected frame type.
 */
public class TestHttp2ParserValidateFrame {

    private static final int MAX_FRAME_SIZE = 16 * 1024;

    private static Http2Parser createParser() {
        Http2Parser.Input input = new Http2Parser.Input() {
            @Override
            public boolean fill(boolean block, byte[] data, int offset, int length) {
                return false;
            }

            @Override
            public int getMaxFrameSize() {
                return MAX_FRAME_SIZE;
            }
        };
        Http2Parser.Output output = (Http2Parser.Output) Proxy.newProxyInstance(
                TestHttp2ParserValidateFrame.class.getClassLoader(),
                new Class<?>[] { Http2Parser.Output.class },
                (proxy, method, args) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
        return new Http2Parser("test", input, output);
    }

    private static Http2Exception validate(FrameType expected, FrameType actual, int streamId,
            int payloadSize) {
        try {
            createParser().validateFrame(expected, actual, streamId, 0, payloadSize);
        } catch (Http2Exception e) {
            return e;
        }
        return null;
    }

    @Test
    public void testOversizedUnexpectedFrameIsConnectionError() {
        Http2Exception e = validate(FrameType.SETTINGS, FrameType.DATA, 1, MAX_FRAME_SIZE + 1);
        Assert.assertTrue(String.valueOf(e), e instanceof ConnectionException);
        Assert.assertEquals(Http2Error.FRAME_SIZE_ERROR, e.getError());
    }

    @Test
    public void testUnexpectedFrameOnWrongStreamIsConnectionError() {
        // DATA is never valid on stream 0
        Http2Exception e = validate(FrameType.SETTINGS, FrameType.DATA, 0, 10);
        Assert.assertTrue(String.valueOf(e), e instanceof ConnectionException);
        Assert.assertEquals(Http2Error.PROTOCOL_ERROR, e.getError());
    }

    @Test
    public void testUnexpectedFrameWithBadPayloadSizeIsConnectionError() {
        // PING must have an 8 byte payload and is only valid on stream 0
        Http2Exception e = validate(FrameType.SETTINGS, FrameType.PING, 0, 9);
        Assert.assertTrue(String.valueOf(e), e instanceof ConnectionException);
        Assert.assertEquals(Http2Error.FRAME_SIZE_ERROR, e.getError());
    }

    @Test
    public void testUnexpectedFrameOnlyIsStreamError() {
        Http2Exception e = validate(FrameType.SETTINGS, FrameType.DATA, 1, 10);
        Assert.assertTrue(String.valueOf(e), e instanceof StreamException);
        Assert.assertEquals(Http2Error.PROTOCOL_ERROR, e.getError());
    }

    @Test
    public void testExpectedFrameIsValid() {
        Assert.assertNull(validate(FrameType.DATA, FrameType.DATA, 1, 10));
    }

    @Test
    public void testNoExpectedFrameIsValid() {
        Assert.assertNull(validate(null, FrameType.PING, 0, 8));
    }
}
