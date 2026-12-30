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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import org.junit.Assert;
import org.junit.Test;

import org.apache.tomcat.util.net.TLSClientHelloExtractor.ExtractorResult;

public class TestTLSClientHelloExtractor {

    @Test
    public void testInputNeedRead01() throws IOException {
        ByteBuffer testInput = ByteBuffer.allocate(1024);
        doTestInputNeedRead(testInput);
    }


    @Test(expected=IOException.class)
    public void testInputMalformed01() throws IOException {
        ByteBuffer testInput = ByteBuffer.allocate(1024);

        // TLS handshake
        testInput.put((byte) 22);
        // TLS 1.0
        testInput.put((byte) 3);
        testInput.put((byte) 1);
        // Record length 0 (correct, but not legal)
        testInput.put((byte) 0);
        testInput.put((byte) 0);

        doTestInputNeedRead(testInput);
    }


    @Test(expected=IOException.class)
    public void testInputMalformed02() throws IOException {
        ByteBuffer testInput = ByteBuffer.allocate(1024);

        // TLS handshake
        testInput.put((byte) 22);
        // TLS 1.0
        testInput.put((byte) 3);
        testInput.put((byte) 1);
        // Record length 4
        testInput.put((byte) 0);
        testInput.put((byte) 4);
        // Type 1 (client hello)
        testInput.put((byte) 1);
        // Client hello size 0 (correct, but not legal)
        testInput.put((byte) 0);
        testInput.put((byte) 0);
        testInput.put((byte) 0);

        doTestInputNeedRead(testInput);
    }


    @Test
    public void testSniHostName() throws IOException {
        TLSClientHelloExtractor extractor = new TLSClientHelloExtractor(createClientHello("foobar"));
        Assert.assertEquals(ExtractorResult.COMPLETE, extractor.getResult());
        Assert.assertEquals("foobar", extractor.getSNIValue());
    }


    @Test(expected=IOException.class)
    public void testSniHostNameTrailingPeriod() throws IOException {
        // RFC 6066 does not allow a trailing period in the SNI host name
        new TLSClientHelloExtractor(createClientHello("foobar."));
    }


    private static ByteBuffer createClientHello(String sniHostName) {
        byte[] name = sniHostName.getBytes(StandardCharsets.US_ASCII);

        ByteBuffer sni = ByteBuffer.allocate(name.length + 9);
        // Extension type 0 (server name)
        sni.putChar((char) 0);
        // Extension data size
        sni.putChar((char) (name.length + 5));
        // Server name list size
        sni.putChar((char) (name.length + 3));
        // Name type 0 (host name)
        sni.put((byte) 0);
        sni.putChar((char) name.length);
        sni.put(name);

        ByteBuffer hello = ByteBuffer.allocate(1024);
        // Version TLS 1.2
        hello.put((byte) 3);
        hello.put((byte) 3);
        // Random
        hello.put(new byte[32]);
        // Session ID length 0
        hello.put((byte) 0);
        // One cipher suite (TLS_RSA_WITH_AES_128_CBC_SHA)
        hello.putChar((char) 2);
        hello.putChar((char) 0x002f);
        // One compression method (null)
        hello.put((byte) 1);
        hello.put((byte) 0);
        // Extensions
        hello.putChar((char) sni.capacity());
        hello.put(sni.array());
        hello.flip();

        ByteBuffer result = ByteBuffer.allocate(2048);
        // TLS handshake record, TLS 1.0
        result.put((byte) 22);
        result.put((byte) 3);
        result.put((byte) 1);
        // Record length
        result.putChar((char) (hello.remaining() + 4));
        // Client hello
        result.put((byte) 1);
        result.put((byte) 0);
        result.putChar((char) hello.remaining());
        result.put(hello);
        return result;
    }


    public void doTestInputMalformed(ByteBuffer input) throws IOException {
        TLSClientHelloExtractor extractor = new TLSClientHelloExtractor(input);
        // Expect this to fail
        extractor.getResult();
    }


    public void doTestInputNeedRead(ByteBuffer input) throws IOException {
        TLSClientHelloExtractor extractor = new TLSClientHelloExtractor(input);
        // Expect this to fail
        ExtractorResult result = extractor.getResult();
        Assert.assertEquals(ExtractorResult.NEED_READ, result);
    }
}
