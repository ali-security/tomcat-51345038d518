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
package org.apache.catalina.valves;

import java.io.CharArrayWriter;

import org.junit.Assert;
import org.junit.Test;

import org.apache.catalina.connector.Connector;
import org.apache.catalina.connector.Request;

/*
 * Checks that the request line (%r), query string (%q) and request URI (%U)
 * elements escape untrusted input before it is written to the access log.
 */
public class TestAbstractAccessLogValveRequestEscape {

    private static Request createRequest(final String method, final String uri, final String query) {
        return new Request(new Connector()) {
            @Override
            public String getMethod() {
                return method;
            }

            @Override
            public String getRequestURI() {
                return uri;
            }

            @Override
            public String getQueryString() {
                return query;
            }

            @Override
            public String getProtocol() {
                return "HTTP/1.1";
            }
        };
    }

    private static String render(AbstractAccessLogValve.AccessLogElement element, Request request) {
        CharArrayWriter buf = new CharArrayWriter();
        element.addElement(buf, null, request, null, 0);
        return buf.toString();
    }

    @Test
    public void testRequestElementEscapesUri() {
        Request request = createRequest("GET", "/a\nb\"c", null);
        Assert.assertEquals("GET /a\\nb\\\"c HTTP/1.1",
                render(new AbstractAccessLogValve.RequestElement(), request));
    }

    @Test
    public void testRequestElementEscapesQuery() {
        Request request = createRequest("GET", "/", "x=\r\n\u0001");
        Assert.assertEquals("GET /?x=\\r\\n\\u0001 HTTP/1.1",
                render(new AbstractAccessLogValve.RequestElement(), request));
    }

    @Test
    public void testRequestElementEmptyQuery() {
        Request request = createRequest("GET", "/", "");
        Assert.assertEquals("GET /? HTTP/1.1",
                render(new AbstractAccessLogValve.RequestElement(), request));
    }

    @Test
    public void testRequestElementQuery() {
        Request request = createRequest("GET", "/", "data=123");
        Assert.assertEquals("GET /?data=123 HTTP/1.1",
                render(new AbstractAccessLogValve.RequestElement(), request));
    }

    @Test
    public void testQueryElementEscapes() {
        Request request = createRequest("GET", "/", "a\tb\\c");
        Assert.assertEquals("?a\\tb\\\\c",
                render(new AbstractAccessLogValve.QueryElement(), request));
    }

    @Test
    public void testQueryElementEmptyQuery() {
        Request request = createRequest("GET", "/", "");
        Assert.assertEquals("?",
                render(new AbstractAccessLogValve.QueryElement(), request));
    }

    @Test
    public void testQueryElementNoQuery() {
        Request request = createRequest("GET", "/", null);
        Assert.assertEquals("",
                render(new AbstractAccessLogValve.QueryElement(), request));
    }

    @Test
    public void testRequestURIElementEscapes() {
        Request request = createRequest("GET", "/a\u007fb\u00e9", null);
        Assert.assertEquals("/a\\u007fb\\u00e9",
                render(new AbstractAccessLogValve.RequestURIElement(), request));
    }
}
