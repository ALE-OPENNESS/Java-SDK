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

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.SSLContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ale.o2g.O2GAuthenticationException;
import com.ale.o2g.O2GCredentialsRejectedException;
import com.ale.o2g.ServiceEndPoint;
import com.ale.o2g.Session;
import com.ale.o2g.SessionMonitoringPolicy;
import com.ale.o2g.SessionMonitoringPolicy.Behavior;
import com.ale.o2g.Subscription;
import com.ale.o2g.SupervisedAccount;
import com.ale.o2g.internal.services.IAuthentication;
import com.ale.o2g.internal.services.ISessions;
import com.ale.o2g.internal.types.AuthenticateResult;
import com.ale.o2g.internal.types.SessionInfo;
import com.ale.o2g.types.Credential;
import com.ale.o2g.types.Host;
import com.ale.o2g.types.O2GServers;

/**
 *
 */
public class ServiceEndPointImpl implements ServiceEndPoint {

    final static Logger logger = LoggerFactory.getLogger(ServiceEndPointImpl.class);

    // Backoff delays in seconds: 2, 4, 8, 16, capped at 30
    private static final long[] BACKOFF_DELAYS_SECONDS = { 2, 4, 8, 16, 30 };

    private static long getBackoffDelay(int attempt) {
        return BACKOFF_DELAYS_SECONDS[Math.min(attempt, BACKOFF_DELAYS_SECONDS.length - 1)];
    }

    // Server configuration
    private final O2GServers servers;
    private final String apiVersion;
    private final SSLContext sslContext;
    private volatile Host currentHost;
    private boolean usingSecondary = false;

    // Monitoring policy
    private SessionMonitoringPolicy sessionMonitoringPolicy = new DefaultSessionMonitoringPolicy();

    // What is needed to recover a session
    private static class SessionContext {

        private final Credential credential;
        private final String applicationName;
        private final SupervisedAccount supervisedAccount;

        // Stored subscription for re-subscription after recovery
        private volatile Subscription subscription;

        // The session given to the application — kept across recoveries
        private volatile SessionImpl session;

        // Guard against concurrent recovery attempts
        private final AtomicBoolean recovering = new AtomicBoolean(false);

        private SessionContext(Credential credential, String applicationName, SupervisedAccount supervisedAccount) {
            this.credential = credential;
            this.applicationName = applicationName;
            this.supervisedAccount = supervisedAccount;
        }
    }

    public ServiceEndPointImpl(O2GServers servers, String apiVersion, SSLContext sslContext) {
        this.servers = servers;
        this.apiVersion = apiVersion;
        this.sslContext = sslContext;
        this.currentHost = servers.getPrimaryHost();
    }

    @Override
    public void setSessionMonitoringPolicy(SessionMonitoringPolicy sessionMonitoringPolicy) {
        this.sessionMonitoringPolicy = sessionMonitoringPolicy;
    }

    @Override
    public Session openSession(Credential credential, String applicationName)
            throws O2GAuthenticationException {
        return openSession(credential, applicationName, null);
    }

    @Override
    public Session openSession(
            Credential credential,
            String applicationName,
            SupervisedAccount supervisedAccount) throws O2GAuthenticationException {

        // Store credentials for recovery
        SessionContext context = new SessionContext(credential, applicationName, supervisedAccount);

        // Retry initial connection until server is reachable or policy aborts
        int attempt = 0;
        while (true) {
            try {
                doOpenSession(context);
                return context.session;
            } 
            catch (O2GCredentialsRejectedException e) {
                logger.error("Initial connection aborted: credentials rejected.");
                throw e;
            }
            catch (Exception e) {
                checkFailover();

                Behavior behavior = sessionMonitoringPolicy.getBehaviorOnConnectFailure(e);
                if (behavior.isAbort()) {
                    logger.error("Initial connection aborted by monitoring policy.");
                    throw new O2GAuthenticationException(e);
                }

                long delay = behavior.getPeriod() > 0
                        ? behavior.getUnit().toSeconds(behavior.getPeriod())
                        : 5;
                logger.error(
                        "Initial connection attempt {} failed. Retrying in {}s...",
                        attempt + 1, delay);
                try {
                    TimeUnit.SECONDS.sleep(delay);
                } 
                catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new O2GAuthenticationException(new InterruptedException("Connection interrupted."));
                }
                attempt++;
            }
        }
    }

    // ── Recovery ─────────────────────────────────────────────────────────────

    /**
     * Called by {@link SessionMonitoringHandler} when either the keep-alive
     * or the chunk stream signals the session is definitively lost.
     * Runs recovery on a dedicated daemon thread.
     */
    private void onSessionLost(SessionContext context) {
        if (context.session.isClosed()) {
            logger.debug("Session lost signal ignored — session is closed.");
            return;
        }

        if (!context.recovering.compareAndSet(false, true)) {
            logger.debug("Session lost signal ignored — recovery already in progress.");
            return;
        }

        Thread recoveryThread = new Thread(() -> {

            logger.error("Session lost. Starting recovery...");

            int attempt = 0;
            boolean recovered = false;

            while (!recovered) {
                checkFailover();

                long delay = getBackoffDelay(attempt);
                logger.debug("Recovery attempt {} in {}s...", attempt + 1, delay);
                try {
                    TimeUnit.SECONDS.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }

                if (context.session.isClosed()) {
                    logger.info("Recovery stopped: session has been closed.");
                    return;
                }

                try {
                    if (!doOpenSession(context)) {
                        logger.info("Recovery stopped: session has been closed.");
                        return;
                    }

                    // Re-subscribe if the application had subscribed
                    if (context.subscription != null) {
                        try {
                            context.session.listenEvents(context.subscription);
                        } catch (Exception e) {
                            logger.error("Recovery: re-subscription failed: {}",
                                    e.getMessage());
                            // Session is valid even if re-subscription fails —
                            // application will be notified via onSessionRecovered
                            // and can re-subscribe manually if needed.
                        }
                    }

                    recovered = true;
                    context.recovering.set(false);
                    logger.info("Recovery successful.");
                    sessionMonitoringPolicy.onSessionRecovered();

                } catch (O2GCredentialsRejectedException e) {
                    // The recovery flag is kept: no other attempt with these credentials
                    logger.error("Recovery aborted: credentials rejected.");
                    sessionMonitoringPolicy.onSessionLost(SessionMonitoringPolicy.CREDENTIALS_REJECTED);
                    return;

                } catch (Exception e) {
                    logger.error("Recovery attempt {} failed: {}",
                            attempt + 1, e.getMessage());
                    attempt++;
                }
            }

        }, "O2G-Recovery");

        recoveryThread.setDaemon(true);
        recoveryThread.start();
    }

    // ── Failover ─────────────────────────────────────────────────────────────

    /**
     * Switches to the secondary server if the primary has failed and geographic
     * HA is configured. Once switched to secondary, stays there permanently.
     */
    private void checkFailover() {
        if (!servers.hasSecondary()) return;

        synchronized (this) {
            if (usingSecondary) return;  // already on secondary — stay there permanently

            logger.warn("Primary server unreachable. Switching to secondary permanently.");
            currentHost = servers.getSecondaryHost();
            usingSecondary = true;
        }

        try {
            sessionMonitoringPolicy.onServerSwitched(servers.getPrimaryHost(), servers.getSecondaryHost());
        }
        catch (RuntimeException e) {
            // The connection must go on
            logger.error("Exception raised by onServerSwitched", e);
        }
    }

    // ── Internal session open ─────────────────────────────────────────────────

    /**
     * Opens a new session on {@link #currentHost} using stored credentials.
     * The first time, creates the session given to the application and wires the
     * session lost callback and subscription callback. During a recovery, moves the
     * existing session onto the new one.
     *
     * @return {@code false} if the application has closed the session during its recovery
     */
    private boolean doOpenSession(SessionContext context) throws Exception {

        Credential credential = context.credential;

        if (logger.isTraceEnabled()) {
            logger.trace("doOpenSession -> bootstrap on {}", currentHost);
        }

        // Bootstrap on current host
        ServiceFactory serviceFactory = new ServiceFactory(apiVersion, sslContext);
        serviceFactory.bootstrap(currentHost);

        // Authenticate
        if (logger.isTraceEnabled()) {
            logger.trace("doOpenSession -> authenticate user {}", credential.getLogin());
        }

        IAuthentication authenticationService = serviceFactory.getAuthenticationService();
        AuthenticateResult authenticateResult = authenticationService.authenticate(credential);

        if (logger.isDebugEnabled()) {
            logger.debug("Authentication done.");
        }

        serviceFactory.setSessionsUri(
                authenticateResult.getPrivateUrl(),
                authenticateResult.getPublicUrl());

        // Open session
        if (logger.isTraceEnabled()) {
            logger.trace("doOpenSession -> open session {}", context.applicationName);
        }

        ISessions sessionsService = serviceFactory.getSessionsService();
        SessionInfo sessionInfo = sessionsService.open(context.applicationName, context.supervisedAccount);
        serviceFactory.setServices(sessionInfo);

        if (logger.isDebugEnabled()) {
            logger.debug("Session opened: TimeToLive = {}", sessionInfo.getTimeToLive());
        }

        if (context.session != null) {
            boolean renewed = context.session.renew(
                    serviceFactory,
                    sessionInfo,
                    authenticateResult.getLoginName(),
                    authenticateResult.isExpired());
            if (!renewed) {
                sessionsService.close();
                serviceFactory.shutdown();
            }
            return renewed;
        }

        // Create session with both callbacks:
        // - onSessionLost: signals ServiceEndPointImpl to start recovery
        // - onSubscriptionCallback: stores subscription for re-subscription after recovery
        context.session = new SessionImpl(
                serviceFactory,
                sessionInfo,
                credential.getLogin(),
                authenticateResult.getLoginName(),
                authenticateResult.isExpired(),
                sessionMonitoringPolicy,
                () -> onSessionLost(context),
                sub -> context.subscription = sub);

        return true;
    }
}
