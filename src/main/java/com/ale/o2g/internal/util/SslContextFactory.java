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

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ale.o2g.types.TlsOptions;

/**
 * Translates the TLS options given by the application.
 */
public class SslContextFactory {

    final static Logger logger = LoggerFactory.getLogger(SslContextFactory.class);

    private static final String DISABLE_HOSTNAME_VERIFICATION = "jdk.internal.httpclient.disableHostnameVerification";

    /**
     * @return the SSL context, or {@code null} if the options do not change the default one
     */
    public static SSLContext create(TlsOptions options) {

        if (options == null) {
            return null;
        }

        if (options.isRejectInsecureEnvironment()) {
            rejectProperty(HttpClientBuilder.DISABLE_SSL, System.getProperty(HttpClientBuilder.DISABLE_SSL) != null);

            // The JDK ignores any other value than an empty one or true
            String value = System.getProperty(DISABLE_HOSTNAME_VERIFICATION);
            rejectProperty(DISABLE_HOSTNAME_VERIFICATION,
                    value != null && (value.isEmpty() || Boolean.parseBoolean(value)));
        }

        TrustManager[] trustManagers;
        try {
            if (options.isAllowSelfSigned()) {
                logger.warn("TLS certificate validation is disabled. Do not use this in production.");
                trustManagers = HttpClientBuilder.getPermissiveTrustManager();
            }
            else if (!options.getCa().isEmpty()) {
                trustManagers = getTrustManagers(options.getCa());
            }
            else {
                return null;
            }

            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers, null);
            return sslContext;
        }
        catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Unable to apply the TLS options.", e);
        }
    }

    private static void rejectProperty(String name, boolean insecure) {
        if (insecure) {
            throw new IllegalStateException("TLS validation is disabled by the system property " + name + ".");
        }
    }

    private static TrustManager[] getTrustManagers(List<Certificate> ca) throws GeneralSecurityException, IOException {
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        for (int i = 0; i < ca.size(); i++) {
            keyStore.setCertificateEntry("ca-" + i, ca.get(i));
        }

        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(keyStore);
        return factory.getTrustManagers();
    }

    private SslContextFactory() {
    }
}
