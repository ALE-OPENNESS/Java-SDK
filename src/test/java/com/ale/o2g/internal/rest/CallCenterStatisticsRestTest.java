/*
* Copyright 2026 ALE International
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

package com.ale.o2g.internal.rest;

import org.junit.jupiter.api.io.TempDir;

import java.util.zip.ZipOutputStream;

import java.util.zip.ZipEntry;

import java.util.concurrent.CompletableFuture;

import java.nio.file.Path;

import java.nio.file.Files;

import java.net.http.HttpResponse;

import java.net.http.HttpRequest;

import java.lang.reflect.Method;

import java.io.ByteArrayOutputStream;

import static org.mockito.Mockito.when;

import static org.mockito.Mockito.mock;

import static org.mockito.ArgumentMatchers.any;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.ale.o2g.internal.types.ccstats.ContextImpl;
import com.ale.o2g.internal.types.ccstats.RequesterImpl;
import com.ale.o2g.internal.types.ccstats.ScheduledReportImpl;
import com.ale.o2g.test.AbstractRestServiceTest;
import com.ale.o2g.types.ccstats.AgentAttributes;
import com.ale.o2g.types.ccstats.AgentByPilotAttributes;
import com.ale.o2g.types.ccstats.AgentFilter;
import com.ale.o2g.types.ccstats.Context;
import com.ale.o2g.types.ccstats.Filter;
import com.ale.o2g.types.ccstats.Format;
import com.ale.o2g.types.ccstats.Language;
import com.ale.o2g.types.ccstats.PilotAbandonedCallsAttributes;
import com.ale.o2g.types.ccstats.PilotAbandonedCallsFilter;
import com.ale.o2g.types.ccstats.Requester;
import com.ale.o2g.types.ccstats.TimeInterval;
import com.ale.o2g.types.ccstats.data.StatisticsData;
import com.ale.o2g.types.ccstats.scheduled.Recurrence;
import com.ale.o2g.types.ccstats.scheduled.ReportObservationPeriod;
import com.ale.o2g.types.ccstats.scheduled.ScheduledReport;
import com.ale.o2g.types.common.DateRange;

class CallCenterStatisticsRestTest extends AbstractRestServiceTest<CallCenterStatisticsRest> {

	protected CallCenterStatisticsRestTest() {
		super(CallCenterStatisticsRest.class, "https://o2g/rest/api/callcenterstatistics");
	}

// --------------------------------------------------
// Requester
// --------------------------------------------------

	@Test
	void testCreateRequester() throws Exception {

		defineResponse(200, "");

		Requester requester = service.createRequester("super1", Language.EN, ZoneOffset.UTC,
				new String[] { "1001", "1002" });

		assertCalledWith(POST, "/scope",
				"{" + "\"supervisor\":{" + "\"identifier\":\"super1\"," + "\"language\":\"EN\"," + "\"timezone\":\"Z\""
						+ "}," + "\"agents\":[{\"number\":\"1001\"},{\"number\":\"1002\"}]" + "}");

		assertNotNull(requester);
		assertEquals("super1", requester.getId());

	}

	@Test
	void testDeleteRequester() throws Exception {

		defineResponse(200, "");

		RequesterImpl requester = new RequesterImpl("sup1", Language.EN, ZoneOffset.UTC);

		boolean result = service.deleteRequester(requester);

		assertCalledWith(DELETE, "/scope/sup1");
		assertTrue(result);
	}

	
// --------------------------------------------------
// Context
// --------------------------------------------------

	@Test
	void testCreateContext() throws Exception {

		defineResponse(200, "{ \"id\":\"ctx1\" }");

		RequesterImpl requester = new RequesterImpl("john doe", Language.EN, ZoneOffset.UTC);

		// filter creation
		AgentFilter filter = Filter.createAgentFilter();
		filter.addNumbers(new String[] { "2000", "2001", "2002" });
		filter.setAgentAttributes(AgentAttributes.acdWorkTDur, AgentAttributes.nbExtInNonAcdDirect);
		filter.setAgentByPilotAttributes(AgentByPilotAttributes.convADur);

		Context context = service.createContext(requester, "the label", "the description", filter);

		assertRequest().method(POST).uri("/scope/john%20doe/ctx").jsonBody(json -> {
	        json.assertValue("$.supervisorId", "john doe");
	        json.assertValue("$.label", "the label");
	        json.assertValue("$.description", "the description");
	        json.assertArrayContains("$.filter.agentFilter.agentAttributes", List.of("acdWorkTDur", "nbExtInNonacdDirect"));
	        json.assertArrayContains("$.filter.agentFilter.pilotAttributes", List.of("convADur"));
	        json.assertArrayContains("$.filter.agentFilter.numbers", List.of("2000", "2001", "2002"));
		});

		assertNotNull(context);
		assertEquals("ctx1", context.getId());
	}

	@Test
	void testCreateContext_PilotAbandonedCallsFilter() throws Exception {

		defineResponse(200, "{ \"id\":\"ctx1\" }");

		PilotAbandonedCallsFilter filter = Filter.createPilotAbandonedCallsFilter();
		filter.addNumbers(new String[] { "3000", "3001" });
		filter.setPilotAbandonedCallsAttributes(PilotAbandonedCallsAttributes.waitingTime, PilotAbandonedCallsAttributes.callerNumber);

		RequesterImpl requester = new RequesterImpl("sup1", Language.EN, ZoneOffset.UTC);
		Context context = service.createContext(requester, "the label", "the description", filter);

		assertRequest().method(POST).uri("/scope/sup1/ctx").jsonBody(json -> {
	        json.assertArrayContains("$.filter.pilotAbandonedCallFilter.attributes", List.of("waitingTime", "callerNumber"));
	        json.assertArrayContains("$.filter.pilotAbandonedCallFilter.numbers", List.of("3000", "3001"));
		});

		assertNotNull(context);
		assertSame(filter, context.getFilter());
	}

	@Test
	void testDeleteContext() throws Exception {

		defineResponse(200, "");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		boolean result = service.deleteContext(context);

		assertCalledWith(DELETE, "/scope/sup1/ctx/ctx1");
		assertTrue(result);
	}

	@Test
	void testGetRequester() throws Exception {

		defineResponse(200, "{ \"id\":\"sup1\" }");

		Requester requester = service.getRequester("sup1");

		assertCalledWith(GET, "/scope/sup1");
		assertNotNull(requester);
	}

	@Test
	void testDeleteContexts() throws Exception {

		defineResponse(200, "");

		RequesterImpl requester = new RequesterImpl("john doe", Language.EN, ZoneOffset.UTC);
		boolean result = service.deleteContexts(requester);

		assertCalledWith(DELETE, "/scope/john%20doe/ctx");
		assertTrue(result);
	}
	
	@Test
	void testGetContexts() throws Exception {

		defineResponse(200, """
				{
					"contexts": [ {
						"ctxId": "abc-ctx",
						"supervisorId": "john doe",
						"label": "the Label",
						"description:": "the description",
						"isSheduled": true
					}]
				}
				""");

		RequesterImpl requester = new RequesterImpl("john doe", Language.EN, ZoneOffset.UTC);
		Collection<Context> contexts = service.getContexts(requester);

		assertCalledWith(GET, "/scope/john%20doe/ctx");
		assertNotNull(contexts);
		assertEquals(1, contexts.size());
	}	

	@Test
	void testGetContext() throws Exception {

		defineResponse(200, """
				{

					"ctxId": "abc-ctx",
					"supervisorId": "john doe",
					"label": "the Label",
					"description:": "the description",
					"isSheduled": true
				}
				""");

		RequesterImpl requester = new RequesterImpl("john doe", Language.EN, ZoneOffset.UTC);
		Context context = service.getContext(requester, "abc-ctx");

		assertCalledWith(GET, "/scope/john%20doe/ctx/abc-ctx");
		assertNotNull(context);
		assertEquals("the Label", context.getLabel());
	}	


	@Test
	void testUpdateContext() throws Exception {

		defineResponse(200, "");

		Context context = new ContextImpl("ctx1", "sup1");
		context.setDescription("A statistic report description");
		context.setLabel("the label");

		// filter creation
		AgentFilter filter = Filter.createAgentFilter();
		filter.addNumbers(new String[] { "2000", "2001", "2002" });
		filter.setAgentAttributes(AgentAttributes.acdWorkTDur, AgentAttributes.nbExtInNonAcdDirect);
		filter.setAgentByPilotAttributes(AgentByPilotAttributes.convADur);
		context.setFilter(filter);
		
		boolean result = service.updateContext(context);

		assertRequest().method(PUT).uri("/scope/sup1/ctx/ctx1").jsonBody(json -> {
			json.assertValue("$.supervisorId", "sup1");
	        json.assertValue("$.description", "A statistic report description");
	        json.assertValue("$.label", "the label");
	        json.assertArrayContains("$.filter.agentFilter.agentAttributes", List.of("acdWorkTDur", "nbExtInNonacdDirect"));
	        json.assertArrayContains("$.filter.agentFilter.pilotAttributes", List.of("convADur"));
	        json.assertArrayContains("$.filter.agentFilter.numbers", List.of("2000", "2001", "2002"));
		});

		assertTrue(result);
	}	

	@Test
	void testUpdateContext_PilotAbandonedCallsFilter() throws Exception {

		defineResponse(200, "");

		PilotAbandonedCallsFilter filter = Filter.createPilotAbandonedCallsFilter();
		filter.addNumbers(new String[] { "3000", "3001" });
		filter.setPilotAbandonedCallsAttributes(PilotAbandonedCallsAttributes.waitingTime, PilotAbandonedCallsAttributes.callerNumber);

		Context context = new ContextImpl("ctx1", "sup1");
		context.setFilter(filter);

		boolean result = service.updateContext(context);

		assertRequest().method(PUT).uri("/scope/sup1/ctx/ctx1").jsonBody(json -> {
	        json.assertArrayContains("$.filter.pilotAbandonedCallFilter.attributes", List.of("waitingTime", "callerNumber"));
	        json.assertArrayContains("$.filter.pilotAbandonedCallFilter.numbers", List.of("3000", "3001"));
		});

		assertTrue(result);
	}

	@Test
	void testGetContext_PilotAbandonedCallsFilter() throws Exception {

		defineResponse(200, """
				{
					"ctxId": "ctx1",
					"supervisorId": "sup1",
					"filter": { "pilotAbandonedCallFilter": { "numbers": ["3000"], "attributes": ["waitingTime"] } }
				}
				""");

		Context context = service.getContext(new RequesterImpl("sup1", Language.EN, ZoneOffset.UTC), "ctx1");

		PilotAbandonedCallsFilter filter = assertInstanceOf(PilotAbandonedCallsFilter.class, context.getFilter());
		assertEquals(Set.of("3000"), filter.getNumbers());
		assertEquals(Set.of(PilotAbandonedCallsAttributes.waitingTime), filter.getPilotAbandonedCallsAttributes());
	}
	
// --------------------------------------------------
// Data
// --------------------------------------------------

	@Test
	void testGetDataRange() throws Exception {

		defineResponse(200, "{ }");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		DateRange range = new DateRange(LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0));

		StatisticsData data = service.getData(context, range);

		assertCalledWith(GET,
				"/scope/sup1/ctx/ctx1/days/data?begindate=2026-01-01+00%3A00&enddate=2026-01-02+00%3A00&format=json");

		assertNotNull(data);
	}

	@Test
	void testGetDataRangeShortHeader() throws Exception {

		defineResponse(200, "{ }");

		ContextImpl context = new ContextImpl("ctx1", "sup1");
		context.setShortHeader(true);

		DateRange range = new DateRange(LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 2, 0, 0));

		StatisticsData data = service.getData(context, range);

		assertCalledWith(GET,
				"/scope/sup1/ctx/ctx1/days/data?begindate=2026-01-01+00%3A00&enddate=2026-01-02+00%3A00&format=json&shortHeader");

		assertNotNull(data);
	}

	@Test
	void testGetDataOneDayWithSlot() throws Exception {

		defineResponse(200, "{ }");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		StatisticsData data = service.getData(context, LocalDate.of(2024, 1, 1), TimeInterval.HOUR);

		assertCalledWith(GET, "/scope/sup1/ctx/ctx1/oneday/data?date=2024-01-01+00%3A00&slotType=anHour&format=json");

		assertNotNull(data);
	}

	@Test
	void testGetDataOneDayWithSlotShortHeader() throws Exception {

		defineResponse(200, "{ }");

		ContextImpl context = new ContextImpl("ctx1", "sup1");
		context.setShortHeader(true);

		StatisticsData data = service.getData(context, LocalDate.of(2024, 1, 1), TimeInterval.HOUR);

		assertCalledWith(GET, "/scope/sup1/ctx/ctx1/oneday/data?date=2024-01-01+00%3A00&slotType=anHour&format=json&shortHeader");

		assertNotNull(data);
	}
	
// --------------------------------------------------
// Scheduled reports
// --------------------------------------------------

	@Test
	void testCreateScheduledReport() throws Exception {

		defineResponse(200, "{ \"id\":\"rep1\" }");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		ScheduledReport report = service.createScheduledReport(context, "Statistic report",
				"A statistic report description", ReportObservationPeriod.onCurrentMonth(), Recurrence.monthly(15),
				Format.EXCEL, new String[] { "john.doe@mycompany.com", "emily.brown@supervisor.com" });

		
		assertRequest().method(POST).uri("/scope/sup1/ctx/ctx1/schedule").jsonBody(json -> {
			json.assertValue("$.name", "Statistic report");
	        json.assertValue("$.description", "A statistic report description");
	        json.assertValue("$.obsPeriod.periodType", "currentMonth");
	        json.assertValue("$.frequency.periodicity", "monthly");
	        json.assertValue("$.frequency.dayInMonth", 15);
	        json.assertValue("$.fileType", "xls");

	        // array of recipients
	        json.assertArrayContains("$.recipients", List.of("john.doe@mycompany.com", "emily.brown@supervisor.com"));
		});

		assertNotNull(report);
		assertEquals("rep1", report.getId());
	}

	@Test
	void testDeleteScheduledReport() throws Exception {

		defineResponse(200, "");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		ScheduledReportImpl report = new ScheduledReportImpl(context, "report1", "description 1",
				ReportObservationPeriod.onLastDays(4), null, Format.CSV, new String[] { "john.doe@test.com" });

		boolean result = service.deleteScheduledReport(report);

		assertCalledWith(DELETE, "/scope/sup1/ctx/ctx1/schedule/report1");

		assertTrue(result);
	}

	// --------------------------------------------------
	// Scheduled reports
	// --------------------------------------------------

	@Test
	void testCreateScheduledReport_Once() throws Exception {
	    defineResponse(200, "{ \"id\":\"rep2\" }");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReport report = service.createScheduledReport(
	            context,
	            "Monthly report",
	            "A one-time report",
	            ReportObservationPeriod.onCurrentMonth(),
	            Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertRequest().method(POST).uri("/scope/sup1/ctx/ctx1/schedule").jsonBody(json -> {
	        json.assertValue("$.name", "Monthly report");
	        json.assertValue("$.description", "A one-time report");
	        json.assertValue("$.obsPeriod.periodType", "currentMonth");
	        json.assertValue("$.fileType", "csv");
	        json.assertArrayContains("$.recipients", List.of("john.doe@mycompany.com"));
	    });

	    assertNotNull(report);
	    assertEquals("rep2", report.getId());
	    assertTrue(report.isOnce());
	    assertEquals(Format.CSV, report.getFormat());
	    assertEquals(ScheduledReport.State.NOT_EXECUTED, report.getState());
	    assertFalse(report.isEnable());
	}

	@Test
	void testCreateScheduledReport_Weekly() throws Exception {
	    defineResponse(200, "{ \"id\":\"rep3\" }");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReport report = service.createScheduledReport(
	            context,
	            "Weekly report",
	            "A weekly report",
	            ReportObservationPeriod.onCurrentWeek(),
	            Recurrence.weekly(DayOfWeek.WEDNESDAY),   // Wednesday
	            Format.EXCEL,
	            new String[] { "john.doe@mycompany.com" });

	    assertRequest().method(POST).uri("/scope/sup1/ctx/ctx1/schedule").jsonBody(json -> {
	        json.assertValue("$.name", "Weekly report");
	        json.assertValue("$.description", "A weekly report");
	        json.assertValue("$.fileType", "xls");
	        json.assertValue("$.frequency.periodicity", "weekly");
	        json.assertArrayContains("$.recipients", List.of("john.doe@mycompany.com"));
	    });

	    assertNotNull(report);
	    assertFalse(report.isOnce());
	}

	@Test
	void testGetScheduledReports() throws Exception {
	    defineResponse(200, """
	            {
	                "schedules": [
	                    {
	                        "name": "rep1",
	                        "description": "First report",
	                        "fileType": "xls",
	                        "enable": true
	                    },
	                    {
	                        "name": "rep2",
	                        "description": "Second report",
	                        "fileType": "csv",
	                        "enable": false
	                    }
	                ]
	            }
	            """);

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    Collection<ScheduledReport> reports = service.getScheduledReports(context);

	    assertCalledWith(GET, "/scope/sup1/ctx/ctx1/schedule");
	    assertNotNull(reports);
	    assertEquals(2, reports.size());

	    // Verify context is set on each report
	    reports.forEach(r -> assertEquals(context, r.getContext()));
	}

	@Test
	void testGetScheduledReports_ReturnsNullWhenEmpty() throws Exception {
	    defineResponse(200, "{}");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    Collection<ScheduledReport> reports = service.getScheduledReports(context);

	    assertNull(reports);
	}

	@Test
	void testGetScheduledReport() throws Exception {
	    defineResponse(200, """
	            {
	                "name": "rep1",
	                "description": "First report",
	                "fileType": "xls",
	                "enable": true,
	                "state": "EXECUTED"
	            }
	            """);

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReport report = service.getScheduledReport(context, "rep1");

	    assertCalledWith(GET, "/scope/sup1/ctx/ctx1/schedule/rep1");
	    assertNotNull(report);
	    assertEquals("rep1", report.getId());
	    assertEquals("First report", report.getDescription());
	    assertEquals(Format.EXCEL, report.getFormat());
	    assertTrue(report.isEnable());
	    assertEquals(context, report.getContext());
	}

	@Test
	void testGetScheduledReport_ReturnsNullWhenNotFound() throws Exception {
	    defineResponse(404, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReport report = service.getScheduledReport(context, "unknown");

	    assertCalledWith(GET, "/scope/sup1/ctx/ctx1/schedule/unknown");
	    assertNull(report);
	}

	@Test
	void testUpdateScheduledReport_WithRecurrence() throws Exception {
	    defineResponse(200, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context,
	            "rep1",
	            "Updated description",
	            ReportObservationPeriod.onCurrentMonth(),
	            Recurrence.monthly(1),
	            Format.EXCEL,
	            new String[] { "john.doe@mycompany.com", "jane.smith@mycompany.com" });

	    boolean result = service.updateScheduledReport(report);

	    assertRequest().method(PUT).uri("/scope/sup1/ctx/ctx1/schedule/rep1").jsonBody(json -> {
	        json.assertValue("$.name", "rep1");
	        json.assertValue("$.description", "Updated description");
	        json.assertValue("$.obsPeriod.periodType", "currentMonth");
	        json.assertValue("$.frequency.periodicity", "monthly");
	        json.assertValue("$.frequency.dayInMonth", 1);
	        json.assertValue("$.fileType", "xls");
	        json.assertArrayContains("$.recipients",
	                List.of("john.doe@mycompany.com", "jane.smith@mycompany.com"));
	    });

	    assertTrue(result);
	}

	@Test
	void testUpdateScheduledReport_Once() throws Exception {
	    defineResponse(200, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    // null recurrence → isOnce() = true
	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context,
	            "rep1",
	            "One-time updated",
	            ReportObservationPeriod.onCurrentMonth(),
	            null,
	            Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    boolean result = service.updateScheduledReport(report);

	    assertRequest().method(PUT).uri("/scope/sup1/ctx/ctx1/schedule/rep1").jsonBody(json -> {
	        json.assertValue("$.name", "rep1");
	        json.assertValue("$.description", "One-time updated");
	        json.assertValue("$.fileType", "csv");
	        json.assertArrayContains("$.recipients", List.of("john.doe@mycompany.com"));
	    });

	    assertTrue(result);
	    assertTrue(report.isOnce());
	}

	@Test
	void testUpdateScheduledReport_ChangeFormat() throws Exception {
	    defineResponse(200, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context,
	            "rep1",
	            "Report",
	            ReportObservationPeriod.onCurrentMonth(),
	            Recurrence.monthly(15),
	            Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    // Change format to EXCEL
	    report.setFormat(Format.EXCEL);

	    boolean result = service.updateScheduledReport(report);

	    assertRequest().method(PUT).uri("/scope/sup1/ctx/ctx1/schedule/rep1").jsonBody(json -> {
	        json.assertValue("$.fileType", "xls");
	    });

	    assertTrue(result);
	}

	@Test
	void testSetScheduledReportEnabled() throws Exception {

		defineResponse(200, "");

		ContextImpl context = new ContextImpl("ctx1", "sup1");

		ScheduledReportImpl report = new ScheduledReportImpl(context, "report1", "description 1",
				ReportObservationPeriod.fromDate(LocalDateTime.of(2026, 1, 1, 0, 0), 10), null, Format.CSV,
				new String[] { "john.doe@test.com" });

		boolean result = service.setScheduledReportEnabled(report, true);

		assertCalledWith(POST, "/scope/sup1/ctx/ctx1/schedule/report1/enable?enable=true");

		assertTrue(result);
	}
	

	@Test
	void testSetScheduledReportEnabled_2() throws Exception {
	    defineResponse(200, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(context, "report1", "description 1",
	            ReportObservationPeriod.onCurrentMonth(), null, Format.CSV,
	            new String[] { "john.doe@test.com" });

	    assertTrue(service.setScheduledReportEnabled(report, true));
	    assertCalledWith(POST, "/scope/sup1/ctx/ctx1/schedule/report1/enable?enable=true");
	}

	@Test
	void testSetScheduledReportDisabled() throws Exception {
	    defineResponse(200, "");

	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(context, "report1", "description 1",
	            ReportObservationPeriod.onCurrentMonth(), null, Format.CSV,
	            new String[] { "john.doe@test.com" });

	    assertTrue(service.setScheduledReportEnabled(report, false));
	    assertCalledWith(POST, "/scope/sup1/ctx/ctx1/schedule/report1/enable?enable=false");
	}

	// --------------------------------------------------
	// ScheduledReportImpl unit tests
	// --------------------------------------------------

	@Test
	void testScheduledReportImpl_DefaultState() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "rep1", "description",
	            ReportObservationPeriod.onCurrentMonth(),
	            null, Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertEquals(ScheduledReport.State.NOT_EXECUTED, report.getState());
	    assertFalse(report.isEnable());
	    assertNull(report.getLastExecutionDate());
	    assertFalse(report.hasShortHeaders());
	}

	@Test
	void testScheduledReportImpl_SetShortHeader() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "rep1", "description",
	            ReportObservationPeriod.onCurrentMonth(),
	            null, Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertFalse(report.hasShortHeaders());
	    report.setShortHeader(true);
	    assertTrue(report.hasShortHeaders());
	}

	@Test
	void testScheduledReportImpl_SetRecurrence() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "rep1", "description",
	            ReportObservationPeriod.onCurrentMonth(),
	            null, Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertTrue(report.isOnce());

	    report.setRecurrence(Recurrence.monthly(15));
	    assertFalse(report.isOnce());
	    assertNotNull(report.getRecurrence());
	}

	@Test
	void testScheduledReportImpl_SetRecurrenceToNull() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "rep1", "description",
	            ReportObservationPeriod.onCurrentMonth(),
	            Recurrence.monthly(15), Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertFalse(report.isOnce());

	    report.setRecurrence(null);
	    assertTrue(report.isOnce());
	}

	@Test
	void testScheduledReportImpl_SetRecipients() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "rep1", "description",
	            ReportObservationPeriod.onCurrentMonth(),
	            null, Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    assertEquals(1, report.getRecipients().size());

	    report.setRecipients(new String[] { "a@b.com", "c@d.com", "e@f.com" });
	    assertEquals(3, report.getRecipients().size());
	}

	@Test
	void testScheduledReportImpl_ToString() {
	    ContextImpl context = new ContextImpl("ctx1", "sup1");

	    ScheduledReportImpl report = new ScheduledReportImpl(
	            context, "myReport", "my description",
	            ReportObservationPeriod.onCurrentMonth(),
	            null, Format.CSV,
	            new String[] { "john.doe@mycompany.com" });

	    String str = report.toString();
	    assertTrue(str.contains("myReport"));
	    assertTrue(str.contains("my description"));
	}

    private CompletableFuture<Path> download(int status, byte[] body, Path directory) throws Exception {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(httpClientMock.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenAnswer(i -> CompletableFuture.completedFuture(response));

        Method method = CallCenterStatisticsRest.class.getDeclaredMethod("downloadFile", String.class, Path.class,
                CompletableFuture.class);
        method.setAccessible(true);
        CompletableFuture<Path> promise = new CompletableFuture<>();
        method.invoke(service, "/stats.zip", directory, promise);
        return promise;
    }

    @Test
    void testDownloadedFileStaysInTheDirectory(@TempDir Path dir) throws Exception {
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("../stats.csv"));
            out.write(1);
        }
        Path directory = dir.resolve("reports");

        Path file = download(200, zip.toByteArray(), directory).get();

        assertEquals(directory, file.getParent());
        assertTrue(Files.exists(file));
    }

    @Test
    void testDownloadFailureCompletesThePromise(@TempDir Path dir) throws Exception {
        assertTrue(download(404, "{}".getBytes(), dir).isCompletedExceptionally());
        assertTrue(download(200, "not a zip".getBytes(), dir).isCompletedExceptionally());
    }
}
