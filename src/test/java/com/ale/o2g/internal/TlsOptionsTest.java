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

package com.ale.o2g.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.ale.o2g.O2G;
import com.ale.o2g.O2GAuthenticationException;
import com.ale.o2g.ServiceEndPoint;
import com.ale.o2g.Session;
import com.ale.o2g.Subscription;
import com.ale.o2g.events.routing.RoutingEventListener;
import com.ale.o2g.types.Credential;
import com.ale.o2g.types.Host;
import com.ale.o2g.types.O2GServers;
import com.ale.o2g.types.TlsOptions;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

/**
 * TLS options, on a real HTTPS server whose self-signed certificate is only valid for localhost.
 */
@Timeout(60)
class TlsOptionsTest {

    private static final String PASSWORD = "changeit";

    @TempDir
    static Path dir;

    private static final List<String> requests = new CopyOnWriteArrayList<>();
    private static ExecutorService executor;
    private static HttpsServer server;
    private static volatile String announcedScheme = "https";
    private static Path serverCertificate;
    private static Path otherCertificate;

    private static void keytool(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString()));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
    }

    private static Path createCertificate(String name) throws Exception {
        String keyStore = dir.resolve(name + ".p12").toString();
        Path certificate = dir.resolve(name + ".pem");
        keytool("-genkeypair", "-alias", name, "-keyalg", "EC", "-dname", "CN=" + name, "-ext", "SAN=dns:localhost",
                "-storetype", "PKCS12", "-keystore", keyStore, "-storepass", PASSWORD);
        keytool("-exportcert", "-rfc", "-alias", name, "-keystore", keyStore, "-storepass", PASSWORD,
                "-file", certificate.toString());
        return certificate;
    }

    @BeforeAll
    static void startServer() throws Exception {
        serverCertificate = createCertificate("server");
        otherCertificate = createCertificate("other");

        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(dir.resolve("server.p12"))) {
            keyStore.load(in, PASSWORD.toCharArray());
        }
        KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keyStore, PASSWORD.toCharArray());
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagers.getKeyManagers(), null, null);

        executor = Executors.newCachedThreadPool();
        server = HttpsServer.create(new InetSocketAddress(0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(sslContext));
        server.setExecutor(executor);
        server.createContext("/", TlsOptionsTest::handle);
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop(0);
        executor.shutdownNow();
    }

    private static void handle(HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();

        String path = exchange.getRequestURI().getPath();
        requests.add(path);

        String host = exchange.getRequestHeaders().getFirst("Host");
        String origin = announcedScheme + "://" + host;
        String base = origin + "/api/rest/1.0";
        String body = switch (path) {
        case "/api/rest" -> """
                { "serverInfo": {}, "versions": [ { "id": "1.0", "status": "CURRENT", "internalUrl": "%s/auth" } ] }
                """.formatted(origin);
        case "/auth" -> """
                { "internalUrl": "%s/sessions", "loginName": "oxe1000" }
                """.formatted(base);
        case "/api/rest/1.0/sessions" -> """
                { "timeToLive": 60, "privateBaseUrl": "%s", "services": [
                    { "serviceName": "Subscriptions", "relativeUrl": "/subscriptions" } ] }
                """.formatted(base);
        case "/api/rest/1.0/subscriptions" -> """
                { "status": "ACCEPTED", "subscriptionId": "1", "privatePollingUrl": "%s/poll" }
                """.formatted(origin);
        case "/poll" -> "{\"eventName\":\"OnChannelInformation\",\"text\":\"ready\"}\n";
        default -> "{}";
        };

        exchange.sendResponseHeaders(200, 0);
        OutputStream out = exchange.getResponseBody();
        out.write(body.getBytes(StandardCharsets.UTF_8));
        out.flush();

        // The event channel stays opened
        if (!path.equals("/poll")) {
            exchange.close();
        }
    }

    private static Session open(String host, TlsOptions tlsOptions) throws O2GAuthenticationException {
        requests.clear();
        ServiceEndPoint endPoint = O2G.connect(O2GServers.newBuilder()
                .primaryHost(new Host(host + ":" + server.getAddress().getPort()))
                .build(), tlsOptions);
        endPoint.setSessionMonitoringPolicy(new DefaultSessionMonitoringPolicy() {
            @Override
            public Behavior getBehaviorOnConnectFailure(Exception e) {
                return new Abort();
            }
        });
        return endPoint.openSession(new Credential("user", "pwd"), "test");
    }

    /** Opens a session and an event channel */
    private static void assertAccepted(String host, TlsOptions tlsOptions) throws Exception {
        Session session = open(host, tlsOptions);
        try {
            session.listenEvents(
                    Subscription.newBuilder().addRoutingEventListener(mock(RoutingEventListener.class)).build());
            assertTrue(requests.contains("/poll"));
        }
        finally {
            session.close();
        }
    }

    private static void assertRefused(String host, TlsOptions tlsOptions) {
        assertThrows(O2GAuthenticationException.class, () -> open(host, tlsOptions));
        assertEquals(List.of(), requests);
    }

    @Test
    void testUnknownCertificateIsRefused() throws Exception {
        assertRefused("localhost", null);
        assertRefused("localhost", TlsOptions.newBuilder().build());
        assertRefused("localhost", TlsOptions.newBuilder().caFile(otherCertificate).build());
    }

    @Test
    void testCa() throws Exception {
        assertAccepted("localhost", TlsOptions.newBuilder().caFile(serverCertificate).build());

        // Several concatenated certificates
        String pem = Files.readString(otherCertificate) + Files.readString(serverCertificate);
        TlsOptions options = TlsOptions.newBuilder().ca(pem).build();
        assertEquals(2, options.getCa().size());
        assertAccepted("localhost", options);
    }

    @Test
    void testCaStillChecksTheHostName() throws Exception {
        assertRefused("127.0.0.1", TlsOptions.newBuilder().caFile(serverCertificate).build());
    }

    @Test
    void testAllowSelfSigned() throws Exception {
        assertAccepted("127.0.0.1", TlsOptions.newBuilder().allowSelfSigned().build());
    }

    @Test
    void testHttpUrlsAreSecured() throws Exception {
        // The server only accepts TLS connections
        announcedScheme = "http";
        try {
            assertAccepted("localhost", TlsOptions.newBuilder().caFile(serverCertificate).build());
        }
        finally {
            announcedScheme = "https";
        }
    }

    @Test
    void testInvalidCa() {
        assertThrows(IllegalArgumentException.class, () -> TlsOptions.newBuilder().ca(null));
        assertThrows(IllegalArgumentException.class, () -> TlsOptions.newBuilder().ca(""));
        assertThrows(IllegalArgumentException.class, () -> TlsOptions.newBuilder().ca("/etc/ssl/o2g-ca.pem"));
        assertThrows(IOException.class, () -> TlsOptions.newBuilder().caFile(dir.resolve("missing.pem")));
    }

    @Test
    void testInsecureEnvironment() throws Exception {
        O2GServers servers = O2GServers.newBuilder().primaryHost(new Host("localhost")).build();
        TlsOptions strict = TlsOptions.newBuilder().rejectInsecureEnvironment().build();
        assertNotNull(O2G.connect(servers, strict));

        for (String property : new String[] { "o2g.disable.ssl",
                "jdk.internal.httpclient.disableHostnameVerification" }) {
            System.setProperty(property, "true");
            try {
                assertThrows(IllegalStateException.class, () -> O2G.connect(servers, strict));
                assertNotNull(O2G.connect(servers));

                // The property does not weaken an explicit certification authority
                assertRefused("localhost", TlsOptions.newBuilder().caFile(otherCertificate).build());
            }
            finally {
                System.clearProperty(property);
            }
        }
    }
}
