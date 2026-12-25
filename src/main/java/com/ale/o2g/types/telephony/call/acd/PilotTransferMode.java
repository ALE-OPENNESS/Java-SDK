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

package com.ale.o2g.types.telephony.call.acd;

/**
 * {@code PilotTransferMode} defines how a CCD pilot or a RSI point handles the
 * call distribution when a consultation call is initiated.
 *
 * @see com.ale.o2g.TelephonyService#makePilotOrRSIConsultationCall(String, String, PilotTransferMode,
 *      com.ale.o2g.types.telephony.call.CorrelatorData, CallProfile, String)
 *      TelephonyService.makePilotOrRSIConsultationCall
 */
public enum PilotTransferMode {

    /**
     * Forces the supervised mode: the CCD pilot or the RSI point performs a call
     * distribution to select an agent to be alerted.
     */
    FORCE_SUPERVISED,

    /**
     * Forces the non-supervised mode: the CCD pilot or the RSI point does not
     * perform a call distribution. The call can be transferred to it regardless of
     * the agents availability.
     */
    FORCE_NOT_SUPERVISED,

    /**
     * The transfer mode configured on the CCD pilot or the RSI point is used.
     */
    NOT_FORCED
}
