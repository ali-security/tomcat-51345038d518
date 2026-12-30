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
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.util.compat.JrePlatform;

/*
 * CVE-2025-46701: the CGI servlet must locate scripts via the web
 * application's resources (WebResourceRoot) rather than directly via
 * java.io.File so that the resource checks (case sensitivity, symbolic links,
 * etc.) are applied to the script look-up.
 */
public class TestCGIServletScriptLookup extends TomcatBaseTest {

    private static final String SCRIPT_OUTPUT = "CGI-SCRIPT-EXECUTED";


    @Test
    public void testScriptFound() throws Exception {
        Assume.assumeFalse("The test uses a shell script", JrePlatform.IS_WINDOWS);

        File docBase = createDocBase();
        writeScript(new File(docBase, "WEB-INF/cgi/env.sh"));

        ByteChunk out = new ByteChunk();
        int rc = startAndRequest(docBase, "/cgi-bin/env.sh", out);

        Assert.assertEquals(HttpServletResponse.SC_OK, rc);
        Assert.assertEquals(SCRIPT_OUTPUT, out.toString());
    }


    /*
     * On a case insensitive file system, java.io.File resolves "ENV.SH" to
     * "env.sh" which allowed the CGI mapping (and any security constraints
     * defined for the path info) to be bypassed. The WebResourceRoot rejects
     * a request path that does not exactly match the canonical path. On a
     * case sensitive file system the request is also not found.
     */
    @Test
    public void testCaseMismatchNotFound() throws Exception {
        File docBase = createDocBase();
        writeScript(new File(docBase, "WEB-INF/cgi/env.sh"));

        ByteChunk out = new ByteChunk();
        int rc = startAndRequest(docBase, "/cgi-bin/ENV.SH", out);

        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
        Assert.assertFalse(out.toString().contains(SCRIPT_OUTPUT));
    }


    /*
     * The same WebResourceRoot check that rejects case mismatches also rejects
     * paths whose canonical form differs from the requested path, such as a
     * symbolic link (when linking is not allowed) to a script located outside
     * of the web application. A script look-up via java.io.File follows the
     * link and executes the script.
     */
    @Test
    public void testSymbolicLinkNotFound() throws Exception {
        Assume.assumeFalse("The test uses a shell script", JrePlatform.IS_WINDOWS);

        File outside = new File(getTemporaryDirectory(), "cgi-script-outside");
        addDeleteOnTearDown(outside);
        File target = new File(outside, "evil.sh");
        writeScript(target);

        File docBase = createDocBase();
        File link = new File(docBase, "WEB-INF/cgi/link.sh");
        Assert.assertTrue(link.getParentFile().mkdirs());
        try {
            Files.createSymbolicLink(link.toPath(), target.toPath());
        } catch (IOException | UnsupportedOperationException e) {
            Assume.assumeNoException("Unable to create a symbolic link", e);
        }

        ByteChunk out = new ByteChunk();
        int rc = startAndRequest(docBase, "/cgi-bin/link.sh", out);

        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
        Assert.assertFalse(out.toString().contains(SCRIPT_OUTPUT));
    }


    private File createDocBase() {
        File docBase = new File(getTemporaryDirectory(), "cgi-script-lookup");
        addDeleteOnTearDown(docBase);
        return docBase;
    }


    private void writeScript(File script) throws IOException {
        File parent = script.getParentFile();
        Assert.assertTrue(parent.mkdirs() || parent.isDirectory());
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(script), StandardCharsets.ISO_8859_1)) {
            writer.write("#!/bin/sh\nprintf 'Content-Type: text/plain\\r\\n\\r\\n" + SCRIPT_OUTPUT + "'\n");
        }
        // Not supported on all platforms. Only required where the script is
        // expected to be executed.
        script.setExecutable(true);
    }


    private int startAndRequest(File docBase, String uri, ByteChunk out) throws Exception {
        Tomcat tomcat = getTomcatInstance();
        Context ctx = tomcat.addContext("/test", docBase.getAbsolutePath());
        ctx.setPrivileged(true);
        Wrapper w = Tomcat.addServlet(ctx, "cgi", new CGIServlet());
        // Run the script directly
        w.addInitParameter("executable", "");
        w.addInitParameter("cgiPathPrefix", "WEB-INF/cgi");
        ctx.addServletMappingDecoded("/cgi-bin/*", "cgi");

        tomcat.start();

        return getUrl("http://localhost:" + getPort() + "/test" + uri, out, null);
    }
}
