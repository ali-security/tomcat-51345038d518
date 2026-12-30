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
package org.apache.catalina.connector;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.MultipartConfigElement;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;

/*
 * The equivalent post size of the non-file parts of a multipart request is
 * tracked as a long (aligned with FileUpload) with overflow checks, so the
 * maxPostSize limit cannot be bypassed by wrapping the counter. Overflowing
 * an int counter needs more than 2GiB of part data, so these tests check the
 * limit boundary of the long-based accounting instead.
 */
public class TestRequestPostSizeOverflow extends TomcatBaseTest {

    private static final String BOUNDARY = "----TomcatPostSizeBoundary";

    @Test
    public void testFieldWithinMaxPostSize() throws Exception {
        // name (1) + '=' (1) + value (97) + separator (1) = 100
        Assert.assertEquals("OK 1", doRequest(97));
    }


    @Test
    public void testFieldExceedsMaxPostSize() throws Exception {
        // name (1) + '=' (1) + value (98) + separator (1) = 101
        Assert.assertEquals("FAILED", doRequest(98));
    }


    private String doRequest(int valueLength) throws Exception {
        Tomcat tomcat = getTomcatInstance();
        tomcat.getConnector().setMaxPostSize(100);

        Context ctx = tomcat.addContext("", null);
        Wrapper w = Tomcat.addServlet(ctx, "upload", new PartsServlet());
        w.setMultipartConfigElement(new MultipartConfigElement(""));
        ctx.addServletMappingDecoded("/upload", "upload");

        tomcat.start();

        StringBuilder sb = new StringBuilder();
        sb.append("--").append(BOUNDARY).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"f\"\r\n");
        sb.append("\r\n");
        for (int i = 0; i < valueLength; i++) {
            sb.append('y');
        }
        sb.append("\r\n");
        sb.append("--").append(BOUNDARY).append("--\r\n");

        Map<String,List<String>> reqHead = new HashMap<>();
        List<String> ct = new ArrayList<>();
        ct.add("multipart/form-data; boundary=" + BOUNDARY);
        reqHead.put("Content-Type", ct);

        ByteChunk bc = new ByteChunk();
        int rc = postUrl(sb.toString().getBytes(StandardCharsets.ISO_8859_1),
                "http://localhost:" + getPort() + "/upload", bc, reqHead, null);

        Assert.assertEquals(HttpServletResponse.SC_OK, rc);
        return bc.toString().trim();
    }


    private static class PartsServlet extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void doPost(HttpServletRequest req, HttpServletResponse resp)
                throws ServletException, IOException {
            String result;
            try {
                result = "OK " + req.getParts().size();
            } catch (IllegalStateException ise) {
                result = "FAILED";
            }
            resp.setContentType("text/plain");
            resp.getWriter().print(result);
        }
    }
}
