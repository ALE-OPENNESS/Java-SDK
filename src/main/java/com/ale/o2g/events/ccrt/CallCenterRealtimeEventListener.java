/*
* Copyright 2025 ALE International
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

import java.util.EventListener;

/**
 * Defines the interface for receiving call center real-time notifications.
 * <p>
 * A class interested in processing call center real-time events can either:
 * <ul>
 *   <li>Implement this interface and all its methods, or</li>
 *   <li>Extend the {@code CallCenterRealtimeEventAdapter} class, overriding only
 *       the methods of interest.</li>
 * </ul>
 * The listener object created from that class must then be registered with the
 * session using the
 * {@linkplain com.ale.o2g.Session#listenEvents(com.ale.o2g.Subscription)
 * Session.listenEvents} method. When a call center real-time event occurs, the
 * relevant method in the listener object is invoked.
 * <p>
 * The {@linkplain com.ale.o2g.CallCenterRealtimeService CallCenterRealtimeService}
 * is used to define a {@linkplain com.ale.o2g.types.ccrt.Context Context}.
 * This context is unique for an administrator session and specifies the CCD
 * objects that are included in real-time notifications.
 * <p>
 * Call center real-time notifications are delivered periodically at the interval
 * defined in the {@code Context}. Implementations must be <b>thread-safe</b>, as events
 * may be delivered from multiple threads depending on service configuration.
 * <p>
 * Typical usage:
 * <ol>
 *     <li>Create a class implementing {@code CallCenterRealtimeEventListener} or extend 
 *         {@link CallCenterRealtimeEventAdapter}.</li>
 *     <li>Instantiate your concrete listener class.</li>
 *     <li>Register the listener with a {@link com.ale.o2g.Subscription} in a session 
 *         using {@link com.ale.o2g.Session#listenEvents(Subscription)}.</li>
 *     <li>Create a {@link com.ale.o2g.types.ccrt.Context} specifying which real-time 
 *         information should be sent and received.</li>
 *     <li>Start monitoring via {@link com.ale.o2g.CallCenterRealtimeService}.</li>
 * </ol>
 * <p>
 * Example implementation:
 * <pre><code>
 * public class MyRealtimeListener implements CallCenterRealtimeEventListener {
 *     {@literal @}Override
 *     public void onAgentRtiChanged(OnAgentRtiChangedEvent e) {
 *         // Process agent event
 *     }
 *
 *     {@literal @}Override
 *     public void onPilotRtiChanged(OnPilotRtiChangedEvent e) {
 *         // Process pilot event
 *     }
 *
 *     // Implement the other methods, or extend CallCenterRealtimeEventAdapter
 * }
 * </code></pre>
 * <p>
 * After registration, this listener will be notified asynchronously whenever one
 * or more attributes of monitored CCD objects change. Each event contains only the
 * attributes that have changed since the previous notification.
 *
 * @see com.ale.o2g.CallCenterRealtimeService
 * @see com.ale.o2g.types.ccrt.Context
 * @see com.ale.o2g.Session#listenEvents(com.ale.o2g.Subscription)
 * @see CallCenterRealtimeEventAdapter
 * @since 2.7.4
 */
public interface CallCenterRealtimeEventListener extends EventListener {

    /**
     * Called periodically to notify when agents are configured in the
     * real-time context.
     *
     * @param e the event object containing details about the change
     */
    void onAgentRtiChanged(OnAgentRtiChangedEvent e);

    /**
     * Called periodically to notify when pilots are configured in the
     * real-time context.
     *
     * @param e the event object containing details about the change
     */
    void onPilotRtiChanged(OnPilotRtiChangedEvent e);

    /**
     * Called periodically to notify when queues are configured in the
     * real-time context.
     *
     * @param e the event object containing details about the change
     */
    void onQueueRtiChanged(OnQueueRtiChangedEvent e);

    /**
     * Called periodically to notify when agent processing groups are configured in the
     * real-time context.
     *
     * @param e the event object containing details about the change
     */
    void onPGAgentRtiChanged(OnPGAgentRtiChangedEvent e);

    /**
     * Called periodically to notify when processing groups, other than agent groups,
     * are configured in the real-time context.
     *
     * @param e the event object containing details about the change
     */
    void onPGOtherRtiChanged(OnPGOtherRtiChangedEvent e);

    /**
     * Called at the end of each statistics observation period to give the time spent
     * by an agent in each phone state. Requires O2G 2.8 or later.
     * <p>
     * The default implementation does nothing.
     *
     * @param e the event object containing the phone state distribution
     */
    default void onAgentPOSRtiChanged(OnAgentPOSRtiChangedEvent e) {
    }
}
