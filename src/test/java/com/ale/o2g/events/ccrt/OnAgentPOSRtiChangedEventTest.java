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

package com.ale.o2g.events.ccrt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ale.o2g.internal.events.EventBuilder;
import com.ale.o2g.internal.events.O2GEventDescriptor;

class OnAgentPOSRtiChangedEventTest {

    @Test
    void testFull() {
        O2GEventDescriptor descriptor = EventBuilder.get("""
                {
                    "eventName": "OnAgentPOSRtiChanged",
                    "name": "doe",
                    "firstName": "john",
                    "number": "60113",
                    "node": 1,
                    "afeKey": 12,
                    "phoneStateRatio": [
                        { "state": "Idle", "duration": 120 },
                        { "state": "AcdConversation", "duration": 0 }
                    ]
                }
                """);

        assertEquals("onAgentPOSRtiChanged", descriptor.methodName());

        OnAgentPOSRtiChangedEvent e = (OnAgentPOSRtiChangedEvent) descriptor.event();
        assertEquals("doe", e.getName());
        assertEquals("john", e.getFirstName());
        assertEquals("60113", e.getNumber());
        assertEquals(1, e.getNode());
        assertEquals(2, e.getPhoneStateDistribution().size());
        assertEquals(120, e.getDuration(AgentPhoneState.IDLE));
        assertEquals(0, e.getDuration(AgentPhoneState.ACD_TALKING));
        assertEquals(-1, e.getDuration(AgentPhoneState.PAUSE));
    }

    @Test
    void testMin() {
        OnAgentPOSRtiChangedEvent e = (OnAgentPOSRtiChangedEvent) EventBuilder
                .get("{ \"eventName\": \"OnAgentPOSRtiChanged\", \"number\": \"60113\" }").event();

        assertNull(e.getFirstName());
        assertTrue(e.getPhoneStateDistribution().isEmpty());
        assertEquals(-1, e.getDuration(AgentPhoneState.IDLE));
    }
}
