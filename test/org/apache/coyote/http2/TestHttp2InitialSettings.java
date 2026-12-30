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

import org.junit.Assert;
import org.junit.Test;

/*
 * The initial local SETTINGS for max concurrent streams and initial window
 * size must take effect immediately, rather than only once the client has
 * acknowledged them. Otherwise a client that never sends a SETTINGS ACK can
 * ignore the configured limits.
 */
public class TestHttp2InitialSettings {

    @Test
    public void testInitialLimitsAppliedBeforeAck() {
        Http2Protocol protocol = new Http2Protocol();
        protocol.setMaxConcurrentStreams(10);
        protocol.setInitialWindowSize(1024);

        Http2UpgradeHandler handler = new Http2UpgradeHandler(protocol, null, null);

        Assert.assertEquals(10, handler.localSettings.getMaxConcurrentStreams());
        Assert.assertEquals(1024, handler.localSettings.getInitialWindowSize());
    }


    @Test
    public void testForcedSettingStillPendingForAck() {
        ConnectionSettingsLocal settings = new ConnectionSettingsLocal("0");
        settings.set(Setting.MAX_CONCURRENT_STREAMS, 10, true);

        Assert.assertEquals(10, settings.getMaxConcurrentStreams());
        // SETTINGS frame header (9 bytes) plus one 6 byte setting
        Assert.assertEquals(9 + 6, settings.getSettingsFrameForPending().length);
        Assert.assertTrue(settings.ack());
        Assert.assertEquals(10, settings.getMaxConcurrentStreams());
    }


    @Test
    public void testUnforcedSettingWaitsForAck() {
        ConnectionSettingsLocal settings = new ConnectionSettingsLocal("0");
        settings.set(Setting.MAX_CONCURRENT_STREAMS, 10);

        Assert.assertEquals(ConnectionSettingsBase.DEFAULT_MAX_CONCURRENT_STREAMS,
                settings.getMaxConcurrentStreams());
        settings.getSettingsFrameForPending();
        Assert.assertTrue(settings.ack());
        Assert.assertEquals(10, settings.getMaxConcurrentStreams());
    }
}
