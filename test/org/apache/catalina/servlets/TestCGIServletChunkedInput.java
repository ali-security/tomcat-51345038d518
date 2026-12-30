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
package org.apache.catalina.servlets;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.BytesStreamer;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.util.compat.JrePlatform;

/*
 * A request body sent without a Content-Length header (chunked) must still be
 * passed to the CGI script and the script's stdin must always be closed.
 * Previously stdin was neither written nor closed when CONTENT_LENGTH was
 * undefined, leaving the script blocked waiting for input.
 */
public class TestCGIServletChunkedInput extends TomcatBaseTest {

    @Test
    public void testChunkedRequestBody() throws Exception {
        Assume.assumeFalse("The test uses a shell script", JrePlatform.IS_WINDOWS);
        Assume.assumeTrue("The test requires bash", new File("/bin/bash").canExecute());

        File docBase = new File(getTemporaryDirectory(), "cgi-chunked-input");
        addDeleteOnTearDown(docBase);
        File script = new File(docBase, "WEB-INF/cgi/echo.sh");
        Assert.assertTrue(script.getParentFile().mkdirs());
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(script), StandardCharsets.ISO_8859_1)) {
            // Bounded read so that a script that never sees end of input does
            // not block the test forever
            writer.write("#!/bin/bash\n" +
                    "IFS= read -r -t 10 line\n" +
                    "printf 'Content-Type: text/plain\\r\\n\\r\\n[%s]' \"$line\"\n");
        }
        Assert.assertTrue(script.setExecutable(true));

        Tomcat tomcat = getTomcatInstance();
        Context ctx = tomcat.addContext("/test", docBase.getAbsolutePath());
        ctx.setPrivileged(true);
        Wrapper w = Tomcat.addServlet(ctx, "cgi", new CGIServlet());
        // Run the script directly
        w.addInitParameter("executable", "");
        w.addInitParameter("cgiPathPrefix", "WEB-INF/cgi");
        ctx.addServletMappingDecoded("/cgi-bin/*", "cgi");

        tomcat.start();

        Map<String,List<String>> reqHead = new HashMap<>();
        reqHead.put("Content-Type", Collections.singletonList("text/plain"));

        ByteChunk out = new ByteChunk();
        long start = System.nanoTime();
        int rc = postUrl(true, new ChunkedStreamer("hello\n".getBytes(StandardCharsets.ISO_8859_1)),
                "http://localhost:" + getPort() + "/test/cgi-bin/echo.sh", out, reqHead, null);
        long durationMillis = (System.nanoTime() - start) / 1000000;

        Assert.assertEquals(HttpServletResponse.SC_OK, rc);
        Assert.assertEquals("[hello]", out.toString());
        Assert.assertTrue("Script blocked waiting for input [" + durationMillis + "ms]", durationMillis < 8000);
    }


    private static class ChunkedStreamer implements BytesStreamer {

        private byte[] body;

        ChunkedStreamer(byte[] body) {
            this.body = body;
        }

        @Override
        public int getLength() {
            // Unknown length - use chunked encoding
            return -1;
        }

        @Override
        public int available() {
            return body == null ? 0 : body.length;
        }

        @Override
        public byte[] next() {
            byte[] result = body;
            body = null;
            return result;
        }
    }
}
