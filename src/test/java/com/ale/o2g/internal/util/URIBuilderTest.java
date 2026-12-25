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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;

import org.junit.jupiter.api.Test;

class URIBuilderTest {

    @Test
    void testPathSegment() {
        assertEquals("oxe1000", URIBuilder.pathSegment("oxe1000"));
        assertEquals("jean%20dupont", URIBuilder.pathSegment(" jean dupont "));
        assertEquals("..%2Fcalls%3Fx%3Dy%23z", URIBuilder.pathSegment("../calls?x=y#z"));
        assertEquals("%252e%252e", URIBuilder.pathSegment("%2e%2e"));
        assertEquals("a%2Bb%40c", URIBuilder.pathSegment("a+b@c"));
        assertThrows(IllegalArgumentException.class, () -> URIBuilder.pathSegment(".."));
        assertThrows(IllegalArgumentException.class, () -> URIBuilder.pathSegment(" . "));
    }

    @Test
    void testHierarchicalPath() {
        assertEquals("Subscriber/35000/Key%201", URIBuilder.hierarchicalPath("Subscriber/35000/Key 1"));
        assertThrows(IllegalArgumentException.class, () -> URIBuilder.hierarchicalPath("Subscriber/../Users"));
    }

    @Test
    void testCreateHttps() {
        assertEquals(URI.create("https://o2g/api"), URIBuilder.createHttps("https://o2g/api"));
        assertEquals(URI.create("https://o2g/api"), URIBuilder.createHttps("http://o2g/api"));
        assertEquals(URI.create("https://o2g/api"), URIBuilder.createHttps("HTTP://o2g:80/api"));
        assertEquals(URI.create("https://o2g:8080/api"), URIBuilder.createHttps("http://o2g:8080/api"));
    }
}
