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
package org.apache.coyote.http2;

import java.lang.reflect.Field;
import java.util.Map;

import org.junit.Assert;
import org.junit.Test;

/*
 * When a Stream is replaced (recycled) the HPACK decoder must not keep using it
 * as the header emitter. If it did, headers decoded after the replacement would
 * be emitted into a stream that is no longer tracked by the connection.
 */
public class TestHttp2UpgradeHandlerReplaceStream {

    @Test
    public void testReplacedStreamClearedFromHeaderEmitter() throws Exception {
        Http2UpgradeHandler handler = new Http2UpgradeHandler(new Http2Protocol(), null, null);
        Stream stream = createStream(handler, 1);

        HpackDecoder decoder = handler.getHpackDecoder();
        decoder.setHeaderEmitter(stream);

        stream.recycle();

        Assert.assertSame(Http2UpgradeHandler.HEADER_SINK, decoder.getHeaderEmitter());
    }


    @Test
    public void testOtherStreamEmitterNotReplaced() throws Exception {
        Http2UpgradeHandler handler = new Http2UpgradeHandler(new Http2Protocol(), null, null);
        Stream stream1 = createStream(handler, 1);
        Stream stream3 = createStream(handler, 3);

        HpackDecoder decoder = handler.getHpackDecoder();
        decoder.setHeaderEmitter(stream3);

        stream1.recycle();

        Assert.assertSame(stream3, decoder.getHeaderEmitter());
    }


    @Test
    public void testCompareAndSetHeaderEmitter() {
        HpackDecoder decoder = new HpackDecoder();
        HpackDecoder.HeaderEmitter a = new HeaderSink();
        HpackDecoder.HeaderEmitter b = new HeaderSink();
        HpackDecoder.HeaderEmitter c = new HeaderSink();

        decoder.setHeaderEmitter(a);
        decoder.compareAndSetHeaderEmitter(b, c);
        Assert.assertSame(a, decoder.getHeaderEmitter());
        decoder.compareAndSetHeaderEmitter(a, c);
        Assert.assertSame(c, decoder.getHeaderEmitter());
    }


    @SuppressWarnings("unchecked")
    private static Stream createStream(Http2UpgradeHandler handler, int id) throws Exception {
        Stream stream = new Stream(Integer.valueOf(id), handler);
        Field f = Http2UpgradeHandler.class.getDeclaredField("streams");
        f.setAccessible(true);
        ((Map<Integer,AbstractNonZeroStream>) f.get(handler)).put(Integer.valueOf(id), stream);
        return stream;
    }
}
