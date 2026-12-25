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

package com.ale.o2g.internal.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.ale.o2g.SessionMonitoringPolicy;
import com.ale.o2g.events.telephony.OnCallCreatedEvent;
import com.ale.o2g.events.telephony.TelephonyEventAdapter;
import com.ale.o2g.events.telephony.TelephonyEventListener;
import com.ale.o2g.internal.SessionMonitoringHandler;
import com.ale.o2g.internal.util.EventListenersMap;
import com.google.gson.JsonParseException;

/**
 * An event that can not be treated does not prevent from receiving the next ones.
 */
@Timeout(10)
class EventErrorsTest {

    private static final String EVENT = "{\"eventName\":\"OnCallCreated\"}";

    private final BlockingQueue<Exception> errors = new LinkedBlockingQueue<>();
    private final BlockingQueue<O2GEventDescriptor> queue = new ArrayBlockingQueue<>(10);

    private SessionMonitoringHandler handler() {
        SessionMonitoringPolicy policy = mock(SessionMonitoringPolicy.class);
        doAnswer(i -> {
            errors.add(i.getArgument(0));
            // An error of the policy itself is ignored
            throw new IllegalStateException();
        }).when(policy).eventTreatmentException(any());
        return new SessionMonitoringHandler(policy, null, null);
    }

    @Test
    void testListenerException() throws Exception {
        RuntimeException failure = new RuntimeException("application");
        Semaphore received = new Semaphore(0);
        EventListenersMap listeners = new EventListenersMap();
        listeners.add(TelephonyEventListener.class, new TelephonyEventAdapter() {
            @Override
            public void onCallCreated(OnCallCreatedEvent e) {
                received.release();
                throw failure;
            }
        });

        EventDispatcher dispatcher = new EventDispatcher(queue, listeners, handler());
        dispatcher.start();
        try {
            queue.put(EventBuilder.get(EVENT));
            queue.put(EventBuilder.get(EVENT));
            received.acquire(2);
            assertSame(failure, errors.poll(5, TimeUnit.SECONDS));
            assertSame(failure, errors.poll(5, TimeUnit.SECONDS));
        }
        finally {
            dispatcher.stop();
        }
    }

    @Test
    void testInvalidEvent() throws Exception {
        ChunkEventListener listener = new ChunkEventListener(URI.create("https://o2g/poll"), null,
                new EventProcessorImpl(queue, new Semaphore(0)), handler());
        Method readChunks = ChunkEventListener.class.getDeclaredMethod("readChunks", InputStream.class);
        readChunks.setAccessible(true);

        readChunks.invoke(listener, new ByteArrayInputStream(("\n{bad\n" + EVENT + "\n").getBytes()));

        assertEquals(1, errors.size());
        assertInstanceOf(JsonParseException.class, errors.peek());
        assertEquals(1, queue.size());
        assertNotNull(queue.peek().event());
    }
}
