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
package org.apache.tomcat.util.security;

import java.nio.charset.StandardCharsets;

import org.junit.Assert;
import org.junit.Test;

import org.apache.tomcat.util.buf.ByteChunk;

public class TestConstantTime {

    private static ByteChunk chunk(String prefix, String value, String suffix) {
        byte[] all = (prefix + value + suffix).getBytes(StandardCharsets.ISO_8859_1);
        ByteChunk bc = new ByteChunk();
        bc.setBytes(all, prefix.length(), value.length());
        return bc;
    }


    @Test
    public void testByteChunkEqual() {
        Assert.assertTrue(ConstantTime.equals(chunk("", "RIGHTSECRET", ""), "RIGHTSECRET"));
    }


    @Test
    public void testByteChunkWithOffsetEqual() {
        Assert.assertTrue(ConstantTime.equals(chunk("xxxx", "RIGHTSECRET", "yy"), "RIGHTSECRET"));
    }


    @Test
    public void testByteChunkWithOffsetNotEqual() {
        Assert.assertFalse(ConstantTime.equals(chunk("RIGHT", "WRONGSECRET", ""), "RIGHTSECRET"));
    }


    @Test
    public void testByteChunkDifferentLength() {
        Assert.assertFalse(ConstantTime.equals(chunk("", "RIGHTSECRE", ""), "RIGHTSECRET"));
        Assert.assertFalse(ConstantTime.equals(chunk("", "RIGHTSECRETX", ""), "RIGHTSECRET"));
        Assert.assertFalse(ConstantTime.equals(chunk("", "", ""), "RIGHTSECRET"));
        Assert.assertFalse(ConstantTime.equals(chunk("", "A", ""), ""));
        Assert.assertTrue(ConstantTime.equals(chunk("", "", ""), ""));
    }


    @Test
    public void testByteChunkHighByte() {
        // byte 0xE9 must compare equal to char U+00E9, not to a negative value
        Assert.assertTrue(ConstantTime.equals(chunk("", "secrét", ""), "secrét"));
        Assert.assertFalse(ConstantTime.equals(chunk("", "secrét", ""), "secr￩t"));
    }


    @Test
    public void testByteChunkNull() {
        Assert.assertTrue(ConstantTime.equals((ByteChunk) null, (String) null));
        Assert.assertFalse(ConstantTime.equals((ByteChunk) null, "a"));
        Assert.assertFalse(ConstantTime.equals(chunk("", "a", ""), null));
    }


    @Test
    public void testStringEqual() {
        Assert.assertTrue(ConstantTime.equals("abc", "abc", false));
        Assert.assertFalse(ConstantTime.equals("abc", "abd", false));
        Assert.assertFalse(ConstantTime.equals("abc", "ab", false));
        Assert.assertTrue(ConstantTime.equals("ABC", "abc", true));
        Assert.assertFalse(ConstantTime.equals("ABC", "abc", false));
    }


    @Test
    public void testBytesEqual() {
        Assert.assertTrue(ConstantTime.equals(new byte[] { 1, 2 }, new byte[] { 1, 2 }));
        Assert.assertFalse(ConstantTime.equals(new byte[] { 1, 2 }, new byte[] { 1, 3 }));
    }
}
