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

package com.ale.o2g.types;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * TLS options controlling how the SDK validates the certificate of the O2G
 * server. They apply to the REST requests and to the event channel, and only to
 * the connections made by the SDK.
 *
 * <p>Without any option, the certificate is validated with the default trust
 * store of the JVM.
 *
 * <p><b>Private certification authority:</b>
 * <pre>{@code
 * ServiceEndPoint endPoint = O2G.connect(servers, TlsOptions.newBuilder()
 *     .caFile(Path.of("/etc/ssl/certs/o2g-ca.pem"))
 *     .build());
 * }</pre>
 *
 * <p><b>Self-signed certificate (development and test only):</b>
 * <pre>{@code
 * ServiceEndPoint endPoint = O2G.connect(servers, TlsOptions.newBuilder()
 *     .allowSelfSigned()
 *     .build());
 * }</pre>
 *
 * @see com.ale.o2g.O2G#connect(O2GServers, TlsOptions)
 */
public final class TlsOptions {

    private final List<Certificate> ca;
    private final boolean allowSelfSigned;
    private final boolean rejectInsecureEnvironment;

    private TlsOptions(List<Certificate> ca, boolean allowSelfSigned, boolean rejectInsecureEnvironment) {
        this.ca = List.copyOf(ca);
        this.allowSelfSigned = allowSelfSigned;
        this.rejectInsecureEnvironment = rejectInsecureEnvironment;
    }

    /**
     * Returns the certificates used to validate the certificate of the O2G server.
     *
     * @return the certificates, or an empty list if the default trust store of the
     *         JVM is used
     */
    public List<Certificate> getCa() {
        return ca;
    }

    /**
     * Returns whether the validation of the certificate is disabled.
     *
     * @return {@code true} if any certificate is accepted; {@code false} otherwise
     */
    public boolean isAllowSelfSigned() {
        return allowSelfSigned;
    }

    /**
     * Returns whether the connection is refused when a system property disables the
     * TLS validation.
     *
     * @return {@code true} if such an environment is refused; {@code false} otherwise
     */
    public boolean isRejectInsecureEnvironment() {
        return rejectInsecureEnvironment;
    }

    /**
     * Returns a new {@link Builder} instance to construct a {@link TlsOptions}.
     *
     * @return a new builder
     */
    public static Builder newBuilder() {
        return new Builder();
    }

    /**
     * Fluent builder for {@link TlsOptions}.
     */
    public static final class Builder {

        private final List<Certificate> ca = new ArrayList<>();
        private boolean allowSelfSigned = false;
        private boolean rejectInsecureEnvironment = false;

        private Builder() {}

        /**
         * Adds certificates used to validate the certificate of the O2G server. They
         * replace the default trust store of the JVM.
         *
         * @param pem one or several concatenated certificates, in PEM format. This is
         *            the content of the certificate file, not its path
         * @return this builder
         * @throws IllegalArgumentException if {@code pem} does not contain a valid
         *                                  certificate
         * @see #caFile(Path)
         */
        public Builder ca(String pem) {
            if (pem == null) {
                throw new IllegalArgumentException("CA certificate must not be null.");
            }
            return addCertificates(pem.getBytes(StandardCharsets.UTF_8));
        }

        /**
         * Adds certificates used to validate the certificate of the O2G server, read
         * from a file. They replace the default trust store of the JVM.
         *
         * @param file a file containing one or several concatenated certificates, in
         *             PEM format
         * @return this builder
         * @throws IOException              if the file can not be read
         * @throws IllegalArgumentException if the file does not contain a valid
         *                                  certificate
         */
        public Builder caFile(Path file) throws IOException {
            if (file == null) {
                throw new IllegalArgumentException("CA certificate file must not be null.");
            }
            return addCertificates(Files.readAllBytes(file));
        }

        private Builder addCertificates(byte[] content) {
            Collection<? extends Certificate> certificates;
            try {
                certificates = CertificateFactory.getInstance("X.509")
                        .generateCertificates(new ByteArrayInputStream(content));
            }
            catch (CertificateException e) {
                throw new IllegalArgumentException("Invalid CA certificate.", e);
            }

            if (certificates.isEmpty()) {
                throw new IllegalArgumentException("No CA certificate found.");
            }
            ca.addAll(certificates);
            return this;
        }

        /**
         * Accepts any certificate, and does not check the host name. This is limited
         * to the connections made by the SDK.
         *
         * <p><b>Only use this in development or test environments.</b>
         *
         * @return this builder
         */
        public Builder allowSelfSigned() {
            this.allowSelfSigned = true;
            return this;
        }

        /**
         * Makes {@link com.ale.o2g.O2G#connect(O2GServers, TlsOptions) O2G.connect}
         * fail if the {@code o2g.disable.ssl} or
         * {@code jdk.internal.httpclient.disableHostnameVerification} system property
         * is set, so that the TLS validation can not be silently bypassed in
         * production.
         *
         * @return this builder
         */
        public Builder rejectInsecureEnvironment() {
            this.rejectInsecureEnvironment = true;
            return this;
        }

        /**
         * Builds and returns a new {@link TlsOptions} instance.
         *
         * @return a new {@link TlsOptions}
         */
        public TlsOptions build() {
            return new TlsOptions(ca, allowSelfSigned, rejectInsecureEnvironment);
        }
    }
}
