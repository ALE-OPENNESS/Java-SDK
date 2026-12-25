/*
* Copyright 2022 ALE International
*
* Permission is hereby granted, free of charge, to any person obtaining a copy of this 
* software and associated documentation files (the "Software"), to deal in the Software 
* without restriction, including without limitation the rights to use, copy, modify, merge, 
* publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons 
* to whom the Software is furnished to do so, subject to the following conditions:
* 
* The above copyright notice and this permission notice shall be included in all copies or 
* substantial portions of the Software.
* 
* THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING 
* BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND 
* NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, 
* DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, 
* OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
*/

package com.ale.o2g.internal.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.concurrent.ExecutionException;

import javax.net.ssl.HttpsURLConnection;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpClientBuilderTest {

    @AfterEach
    void clearProperty() {
        System.clearProperty(HttpClientBuilder.DISABLE_SSL);
    }

    @Test
    void testOnlyHttps() throws Exception {
        HttpClientWrapper client = HttpClientBuilder.getInstance().build();
        HttpRequest request = HttpUtil.GET(URI.create("http://localhost:1/"));

        IOException e = assertThrows(IOException.class, () -> client.send(request, BodyHandlers.ofString()));
        assertEquals("Unsupported protocol: http", e.getMessage());

        ExecutionException async = assertThrows(ExecutionException.class,
                () -> client.sendAsync(request, BodyHandlers.ofString()).get());
        assertInstanceOf(IOException.class, async.getCause());
        assertEquals("Unsupported protocol: http", async.getCause().getMessage());
    }

    @Test
    void testDisableSslValues() {
        assertFalse(HttpClientBuilder.isSslDisabled());
        System.setProperty(HttpClientBuilder.DISABLE_SSL, "false");
        assertFalse(HttpClientBuilder.isSslDisabled());
        System.setProperty(HttpClientBuilder.DISABLE_SSL, "");
        assertTrue(HttpClientBuilder.isSslDisabled());
        System.setProperty(HttpClientBuilder.DISABLE_SSL, "true");
        assertTrue(HttpClientBuilder.isSslDisabled());
    }

    @Test
    void testDisableSslIsLimitedToTheSdk() throws Exception {
        Object factory = HttpsURLConnection.getDefaultSSLSocketFactory();
        Object verifier = HttpsURLConnection.getDefaultHostnameVerifier();
        System.setProperty(HttpClientBuilder.DISABLE_SSL, "true");
        HttpClientBuilder.getInstance().build();
        assertSame(factory, HttpsURLConnection.getDefaultSSLSocketFactory());
        assertSame(verifier, HttpsURLConnection.getDefaultHostnameVerifier());
    }
}
