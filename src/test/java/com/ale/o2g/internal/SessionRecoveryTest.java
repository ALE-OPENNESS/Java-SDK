/*
* Copyright 2026 ALE International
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.lang.reflect.Field;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.ale.o2g.O2G;
import com.ale.o2g.O2GCredentialsRejectedException;
import com.ale.o2g.ServiceEndPoint;
import com.ale.o2g.Session;
import com.ale.o2g.SessionMonitoringPolicy;
import com.ale.o2g.Subscription;
import com.ale.o2g.TelephonyService;
import com.ale.o2g.events.routing.RoutingEventListener;
import com.ale.o2g.internal.util.HttpClientBuilder;
import com.ale.o2g.internal.util.HttpClientWrapper;
import com.ale.o2g.types.Credential;
import com.ale.o2g.types.Host;
import com.ale.o2g.types.O2GServers;

/**
 * Recovery of a lost session, on fake primary and secondary O2G servers.
 */
@Timeout(30)
class SessionRecoveryTest {

    /** Minimal O2G servers. Each HTTP client has its own cookies, so its own session. */
    private static class FakeServers extends HttpClientBuilder {

        final List<String> requests = new CopyOnWriteArrayList<>();
        volatile boolean primaryAlive = true;
        volatile int authStatus = 200;
        private int nbClients = 0;

        @Override
        public synchronized HttpClientWrapper build(ExecutorService executorService) {
            int client = ++nbClients;
            return new HttpClientWrapper() {

                @Override
                @SuppressWarnings("unchecked")
                public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, BodyHandler<T> handler) {
                    String host = request.uri().getHost();
                    String path = request.uri().getPath();
                    requests.add(client + " " + request.method() + " " + host + path);

                    if (host.equals("primary") && !primaryAlive) {
                        return CompletableFuture.completedFuture((HttpResponse<T>) response(503, ""));
                    }
                    if (path.equals("/auth") && authStatus != 200) {
                        return CompletableFuture.completedFuture((HttpResponse<T>) response(authStatus, ""));
                    }
                    return CompletableFuture.completedFuture((HttpResponse<T>) response(200, body(host, path)));
                }

                @Override
                @SuppressWarnings("unchecked")
                public <T> HttpResponse<T> send(HttpRequest request, BodyHandler<T> handler) throws IOException {
                    requests.add(client + " POLL " + request.uri().getHost());
                    PipedOutputStream stream = new PipedOutputStream();
                    PipedInputStream input = new PipedInputStream(stream);
                    stream.write("{\"eventName\":\"OnChannelInformation\",\"text\":\"ready\"}\n".getBytes());
                    stream.flush();
                    streams.add(stream);
                    return (HttpResponse<T>) response(200, input);
                }
            };
        }

        // Keep the event channels opened
        private final List<PipedOutputStream> streams = new CopyOnWriteArrayList<>();

        private static <T> HttpResponse<T> response(int status, T body) {
            @SuppressWarnings("unchecked")
            HttpResponse<T> response = mock(HttpResponse.class);
            when(response.statusCode()).thenReturn(status);
            when(response.body()).thenReturn(body);
            return response;
        }

        private static String body(String host, String path) {
            String base = "https://" + host + "/api/rest/1.0";
            return switch (path) {
            case "/api/rest" -> """
                    { "serverInfo": {}, "versions": [ { "id": "1.0", "status": "CURRENT", "internalUrl": "https://%s/auth" } ] }
                    """.formatted(host);
            case "/auth" -> """
                    { "internalUrl": "%s/sessions", "loginName": "oxe1000" }
                    """.formatted(base);
            case "/api/rest/1.0/sessions" -> """
                    { "timeToLive": 1, "privateBaseUrl": "%s", "services": [
                        { "serviceName": "Telephony", "relativeUrl": "/telephony" },
                        { "serviceName": "Subscriptions", "relativeUrl": "/subscriptions" } ] }
                    """.formatted(base);
            case "/api/rest/1.0/subscriptions" -> """
                    { "status": "ACCEPTED", "subscriptionId": "1", "privatePollingUrl": "https://%s/poll" }
                    """.formatted(host);
            default -> "{}";
            };
        }

        long count(String suffix) {
            return requests.stream().filter(r -> r.endsWith(suffix)).count();
        }
    }

    private final Semaphore lost = new Semaphore(0);
    private final Semaphore recovered = new Semaphore(0);
    private final List<String> lostReasons = new CopyOnWriteArrayList<>();
    private final List<String> switches = new CopyOnWriteArrayList<>();
    private final List<Session> aliveSessions = new CopyOnWriteArrayList<>();

    private FakeServers servers;
    private Object realBuilder;
    private ServiceEndPoint endPoint;
    private Session session;

    private static Field builderField() throws Exception {
        Field field = HttpClientBuilder.class.getDeclaredField("instance");
        field.setAccessible(true);
        return field;
    }

    @BeforeEach
    void setUp() throws Exception {
        servers = new FakeServers();
        realBuilder = builderField().get(null);
        builderField().set(null, servers);

        endPoint = O2G.connect(O2GServers.newBuilder()
                .primaryHost(new Host("primary"))
                .secondaryHost(new Host("secondary"))
                .build());
        endPoint.setSessionMonitoringPolicy(new DefaultSessionMonitoringPolicy() {
            @Override
            public Behavior getBehaviorOnConnectFailure(Exception e) {
                // The fake servers always answer: do not retry forever if they are broken
                return new Abort();
            }

            @Override
            public void onSessionLost(String reason) {
                lostReasons.add(reason);
                lost.release();
            }

            @Override
            public void onServerSwitched(Host from, Host to) {
                switches.add(from.getPrivateAddress() + " " + to.getPrivateAddress());
                throw new IllegalStateException("must not stop the recovery");
            }

            @Override
            public void onSessionRecovered() {
                recovered.release();
            }

            @Override
            public void sessionKeepAliveDone(Session session) {
                aliveSessions.add(session);
            }
        });
        session = endPoint.openSession(new Credential("user", "pwd"), "test");
    }

    @AfterEach
    void tearDown() throws Exception {
        builderField().set(null, realBuilder);
        if (session != null) {
            session.close();
        }
    }

    private void loseSession() throws InterruptedException {
        servers.primaryAlive = false;
        assertTrue(lost.tryAcquire(10, TimeUnit.SECONDS));
    }

    @Test
    void testSessionAndServicesRemainValidAfterRecovery() throws Exception {

        TelephonyService telephony = session.getTelephonyService();
        telephony.getCalls("oxe1000");
        assertEquals("1 GET primary/api/rest/1.0/telephony/calls", servers.requests.get(servers.requests.size() - 1));

        loseSession();
        assertTrue(recovered.tryAcquire(10, TimeUnit.SECONDS));

        // Same service object, on the new session and the new server
        assertSame(telephony, session.getTelephonyService());
        telephony.getCalls("oxe1000");
        assertEquals(1, servers.count("2 GET secondary/api/rest/1.0/telephony/calls"));

        // The keep alive reports the session known by the application
        aliveSessions.clear();
        TimeUnit.MILLISECONDS.sleep(1500);
        assertFalse(aliveSessions.isEmpty());
        assertSame(session, aliveSessions.get(0));
        assertEquals(0, lost.availablePermits());

        // Closing the session closes the new one
        session.close();
        assertEquals(1, servers.count("2 DELETE secondary/api/rest/1.0/sessions"));
    }

    @Test
    void testEventsAreSubscribedAgainAfterRecovery() throws Exception {

        session.listenEvents(Subscription.newBuilder().addRoutingEventListener(mock(RoutingEventListener.class)).build());
        assertEquals(1, servers.count("POLL primary"));

        loseSession();
        assertTrue(recovered.tryAcquire(15, TimeUnit.SECONDS));
        assertEquals(1, servers.count("POLL secondary"));

        session.close();
        assertEquals(1, servers.count("DELETE secondary/api/rest/1.0/subscriptions/1"));
    }

    @Test
    void testEventChannelClosedByServerIsReopened() throws Exception {

        session.listenEvents(Subscription.newBuilder().addRoutingEventListener(mock(RoutingEventListener.class)).build());

        servers.streams.get(0).close();
        TimeUnit.MILLISECONDS.sleep(1500);

        // Same session, reopened only once
        assertEquals(2, servers.count("POLL primary"));
        assertEquals(0, lost.availablePermits());
        assertEquals(1, servers.count("primary/auth"));
    }

    @Test
    void testServerSwitchIsNotifiedOnce() throws Exception {

        assertEquals(List.of(), switches);

        loseSession();
        assertTrue(recovered.tryAcquire(10, TimeUnit.SECONDS));

        assertEquals(List.of("primary secondary"), switches);
    }

    @Test
    void testRejectedCredentialsStopTheRecovery() throws Exception {

        servers.authStatus = 401;
        loseSession();
        assertTrue(lost.tryAcquire(10, TimeUnit.SECONDS));

        assertEquals(SessionMonitoringPolicy.CREDENTIALS_REJECTED, lostReasons.get(1));
        assertFalse(recovered.tryAcquire(5, TimeUnit.SECONDS));
        assertEquals(1, servers.count("secondary/auth"));
    }

    @Test
    void testRejectedCredentialsStopTheConnection() {

        for (int status : new int[] { 401, 403 }) {
            servers.requests.clear();
            servers.authStatus = status;

            O2GCredentialsRejectedException e = assertThrows(O2GCredentialsRejectedException.class,
                    () -> endPoint.openSession(new Credential("user", "bad"), "test"));
            assertEquals(status, e.getHttpStatus());

            // Neither retried nor sent to the secondary server
            assertEquals(1, servers.count("/auth"));
            assertEquals(List.of(), switches);
        }
    }

    @Test
    void testCloseStopsTheRecovery() throws Exception {

        loseSession();
        session.close();

        assertFalse(recovered.tryAcquire(3, TimeUnit.SECONDS));
        assertEquals(0, servers.count("secondary/auth"));
    }
}
