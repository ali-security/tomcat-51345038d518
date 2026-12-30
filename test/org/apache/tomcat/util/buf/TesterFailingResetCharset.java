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
package org.apache.tomcat.util.buf;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;

/**
 * A Charset whose decoders and encoders throw from {@code reset()}, used to
 * check that recycling a converter survives a failing reset.
 */
public class TesterFailingResetCharset extends Charset {

    public TesterFailingResetCharset() {
        super("x-tester-failing-reset", null);
    }

    @Override
    public boolean contains(Charset cs) {
        return false;
    }

    @Override
    public CharsetDecoder newDecoder() {
        return new FailingDecoder(this);
    }

    @Override
    public CharsetEncoder newEncoder() {
        return new FailingEncoder(this);
    }


    private static class FailingDecoder extends CharsetDecoder {

        private final CharsetDecoder delegate = StandardCharsets.ISO_8859_1.newDecoder();

        FailingDecoder(Charset cs) {
            super(cs, 1, 1);
        }

        @Override
        protected CoderResult decodeLoop(ByteBuffer in, CharBuffer out) {
            return delegate.decode(in, out, false);
        }

        @Override
        protected void implReset() {
            throw new IllegalStateException("Tester decoder reset failure");
        }
    }


    private static class FailingEncoder extends CharsetEncoder {

        private final CharsetEncoder delegate = StandardCharsets.ISO_8859_1.newEncoder();

        FailingEncoder(Charset cs) {
            super(cs, 1, 1);
        }

        @Override
        protected CoderResult encodeLoop(CharBuffer in, ByteBuffer out) {
            return delegate.encode(in, out, false);
        }

        @Override
        protected void implReset() {
            throw new IllegalStateException("Tester encoder reset failure");
        }
    }
}
