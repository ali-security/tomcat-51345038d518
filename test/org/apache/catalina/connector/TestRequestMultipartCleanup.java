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

import java.io.File;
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
 * Temporary files written for uploaded parts must be removed as soon as
 * multi-part processing fails rather than being left for GC.
 */
public class TestRequestMultipartCleanup extends TomcatBaseTest {

    private static final String BOUNDARY = "----TomcatCleanupBoundary";

    @Test
    public void testTempFilesDeletedWhenMaxPostSizeExceeded() throws Exception {
        File uploadDir = new File(getTemporaryDirectory(), "multipart-cleanup");
        Assert.assertTrue(uploadDir.mkdirs() || uploadDir.isDirectory());
        addDeleteOnTearDown(uploadDir);

        Tomcat tomcat = getTomcatInstance();
        // Small limit so the trailing form field triggers the post size check
        // after the file part has already been written to disk
        tomcat.getConnector().setMaxPostSize(100);

        Context ctx = tomcat.addContext("", null);
        Wrapper w = Tomcat.addServlet(ctx, "upload", new PartsServlet());
        w.setMultipartConfigElement(
                new MultipartConfigElement(uploadDir.getAbsolutePath(), -1, -1, 0));
        ctx.addServletMappingDecoded("/upload", "upload");

        tomcat.start();

        StringBuilder sb = new StringBuilder();
        sb.append("--").append(BOUNDARY).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"file\"; filename=\"a.txt\"\r\n");
        sb.append("Content-Type: application/octet-stream\r\n");
        sb.append("\r\n");
        for (int i = 0; i < 4096; i++) {
            sb.append('x');
        }
        sb.append("\r\n");
        sb.append("--").append(BOUNDARY).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"field\"\r\n");
        sb.append("\r\n");
        for (int i = 0; i < 512; i++) {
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
        Assert.assertEquals("FAILED", bc.toString().trim());

        String[] remaining = uploadDir.list();
        Assert.assertNotNull(remaining);
        Assert.assertEquals("Temporary upload files left behind: " + String.join(",", remaining),
                0, remaining.length);
    }


    private static class PartsServlet extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void doPost(HttpServletRequest req, HttpServletResponse resp)
                throws ServletException, IOException {
            String result;
            try {
                req.getParts();
                result = "OK";
            } catch (IllegalStateException ise) {
                result = "FAILED";
            }
            resp.setContentType("text/plain");
            resp.getWriter().print(result);
        }
    }
}
