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

package com.ale.o2g;

/**
 * Signals that the O2G server has refused the login or the password. The SDK does
 * not retry the connection in this case.
 *
 * @see com.ale.o2g.ServiceEndPoint#openSession(com.ale.o2g.types.Credential, String) ServiceEndPoint.openSession
 */
public class O2GCredentialsRejectedException extends O2GAuthenticationException {

    @java.io.Serial
    private static final long serialVersionUID = 2890471653318840127L;

    /** The HTTP status returned by the O2G server. */
    private final int httpStatus;

    /**
     * Constructs an O2GCredentialsRejectedException.
     *
     * @param httpStatus the HTTP status returned by the O2G server
     */
    public O2GCredentialsRejectedException(int httpStatus) {
        this.httpStatus = httpStatus;
    }

    /**
     * Returns the HTTP status returned by the O2G server.
     *
     * @return the HTTP status, 401 or 403
     */
    public int getHttpStatus() {
        return httpStatus;
    }

    @Override
    public String getMessage() {
        return "Credentials rejected by the O2G server (HTTP " + httpStatus + ")";
    }
}
