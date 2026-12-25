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

import java.util.Collection;
import java.util.Collections;

import com.ale.o2g.events.O2GEvent;

/**
 * Event delivered by {@link CallCenterRealtimeEventListener#onAgentPOSRtiChanged(OnAgentPOSRtiChangedEvent)
 * onAgentPOSRtiChanged(OnAgentPOSRtiChangedEvent)} at the end of each statistics observation
 * period. It gives the time spent by a CCD agent in each phone state over this period.
 * <p>
 * This event requires O2G 2.8 or later.
 * <p>
 * Typical usage:
 * <pre><code>
 * {@literal @}Override
 * public void onAgentPOSRtiChanged(OnAgentPOSRtiChangedEvent e) {
 *     int talkingDuration = e.getDuration(AgentPhoneState.ACD_TALKING);
 *     // ...
 * }
 * </code></pre>
 *
 * @see com.ale.o2g.CallCenterRealtimeService
 * @see com.ale.o2g.types.ccrt.Context
 * @see CallCenterRealtimeEventListener#onAgentPOSRtiChanged(OnAgentPOSRtiChangedEvent)
 */
public class OnAgentPOSRtiChangedEvent extends O2GEvent {

    /**
     * {@code PhoneStateDistribution} gives the time spent by the agent in a phone
     * state over the observation period.
     */
    public static class PhoneStateDistribution {

        private AgentPhoneState state;
        private int duration;

        /**
         * Returns the agent's phone state.
         *
         * @return the phone state
         */
        public final AgentPhoneState getState() {
            return state;
        }

        /**
         * Returns the time spent in this phone state.
         *
         * @return the duration in seconds
         */
        public final int getDuration() {
            return duration;
        }

        protected PhoneStateDistribution() {
        }
    }

    private String name;
    private String firstName;
    private String number;
    private int node;
    private Collection<PhoneStateDistribution> phoneStateRatio;

    /**
     * Returns the agent's last name.
     *
     * @return the last name
     */
    public final String getName() {
        return name;
    }

    /**
     * Returns the agent's first name.
     *
     * @return the first name or {@code null} if the agent has no first name
     */
    public final String getFirstName() {
        return firstName;
    }

    /**
     * Returns the agent's directory number.
     *
     * @return the directory number
     */
    public final String getNumber() {
        return number;
    }

    /**
     * Returns the OmniPCX Enterprise node number of the agent.
     *
     * @return the node number
     */
    public final int getNode() {
        return node;
    }

    /**
     * Returns the time spent in each phone state over the observation period.
     *
     * @return the phone states and their duration, never {@code null}
     */
    public final Collection<PhoneStateDistribution> getPhoneStateDistribution() {
        return (phoneStateRatio == null) ? Collections.emptyList() : phoneStateRatio;
    }

    /**
     * Returns the time spent in the specified phone state over the observation
     * period.
     *
     * @param state the phone state
     * @return the duration in seconds or {@code -1} if the event does not contain
     *         this phone state
     */
    public final int getDuration(AgentPhoneState state) {
        for (PhoneStateDistribution distribution : getPhoneStateDistribution()) {
            if (distribution.getState() == state) {
                return distribution.getDuration();
            }
        }
        return -1;
    }

    protected OnAgentPOSRtiChangedEvent() {
    }
}
