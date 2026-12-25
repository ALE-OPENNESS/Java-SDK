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
package com.ale.o2g.internal.rest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ale.o2g.CallCenterStatisticsService;
import com.ale.o2g.O2GRuntimeException;
import com.ale.o2g.events.ccstats.ProgressCallback;
import com.ale.o2g.events.ccstats.ProgressStep;
import com.ale.o2g.internal.events.ccstats.CallCenterStatisticsEventListener;
import com.ale.o2g.internal.events.ccstats.O2GProgressStep;
import com.ale.o2g.internal.events.ccstats.OnAcdStatsProgressEvent;
import com.ale.o2g.internal.types.ccstats.AgentFilterImpl;
import com.ale.o2g.internal.types.ccstats.ContextImpl;
import com.ale.o2g.internal.types.ccstats.PilotAbandonedCallsFilterImpl;
import com.ale.o2g.internal.types.ccstats.PilotFilterImpl;
import com.ale.o2g.internal.types.ccstats.ReportFrequency;
import com.ale.o2g.internal.types.ccstats.RequesterImpl;
import com.ale.o2g.internal.types.ccstats.ScheduledReportImpl;
import com.ale.o2g.internal.util.AssertUtil;
import com.ale.o2g.internal.util.CompressionUtil;
import com.ale.o2g.internal.util.FileUtil;
import com.ale.o2g.internal.util.HttpClientWrapper;
import com.ale.o2g.internal.util.HttpUtil;
import com.ale.o2g.internal.util.URIBuilder;
import com.ale.o2g.types.ccstats.AgentFilter;
import com.ale.o2g.types.ccstats.Context;
import com.ale.o2g.types.ccstats.Filter;
import com.ale.o2g.types.ccstats.Format;
import com.ale.o2g.types.ccstats.Language;
import com.ale.o2g.types.ccstats.PilotAbandonedCallsFilter;
import com.ale.o2g.types.ccstats.Requester;
import com.ale.o2g.types.ccstats.TimeInterval;
import com.ale.o2g.types.ccstats.data.StatisticsData;
import com.ale.o2g.types.ccstats.scheduled.Recurrence;
import com.ale.o2g.types.ccstats.scheduled.ReportObservationPeriod;
import com.ale.o2g.types.ccstats.scheduled.ScheduledReport;
import com.ale.o2g.types.common.DateRange;

/**
 *
 */
public class CallCenterStatisticsRest extends AbstractRESTService implements CallCenterStatisticsService, CallCenterStatisticsEventListener {

	final static Logger logger = LoggerFactory.getLogger(CallCenterStatisticsRest.class);

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");        
    
    // A helper class to retrieve statistics files
    private static class StatAsyncRequest {
        
        private Path directory;
        private ProgressCallback progressCallback;
        private CompletableFuture<Path> promise;
        
        protected StatAsyncRequest(Path directory, ProgressCallback progressCallback) {
            this.directory = directory;
            this.progressCallback = progressCallback;
            this.promise = new CompletableFuture<Path>();
        }

        public CompletableFuture<Path> getPromise() {
            return this.promise;
        }

        public void reportProgress(ProgressStep step, int nbObjects, int processedObject) {
            if (this.progressCallback != null) {
                
                int progress;
                if (nbObjects > 0) {
                    progress = (int)(100.0 * (float)processedObject / (float)nbObjects);
                }
                else {
                    progress = 0;
                }
                
                this.progressCallback.onProgress(step, progress);
            }
        }

        public Path getDirectory() {
            return this.directory;
        }
    }
        
    
    private static class StatsContexts {
        private Collection<ContextImpl> contexts;
    }

    private static class ScheduledReports {
        private Collection<ScheduledReportImpl> schedules;
    }

    
    private static record StatsSchedule(String name, String description, ReportObservationPeriod obsPeriod, ReportFrequency frequency, Format fileType, String[] recipients) {
        
    }
    
    
    private static record StatsFilter(AgentFilterImpl agentFilter, PilotFilterImpl pilotFilter,
            PilotAbandonedCallsFilterImpl pilotAbandonedCallFilter) {

        static StatsFilter of(Filter filter) {
            if (filter instanceof AgentFilter) {
                return new StatsFilter((AgentFilterImpl) filter, null, null);
            }
            else if (filter instanceof PilotAbandonedCallsFilter) {
                return new StatsFilter(null, null, (PilotAbandonedCallsFilterImpl) filter);
            }
            else {
                return new StatsFilter(null, (PilotFilterImpl) filter, null);
            }
        }
    }

    private static record Supervised(String number) {
    }

    private static record StatsScope(RequesterImpl supervisor, Supervised[] agents) {
    }

    private static record StatsContext(String supervisorId, String label, String description, StatsFilter filter) {
    }

    private static record RespId(String id) {
    }

    
    // Use to manage async file downloading
    private StatAsyncRequest currentAsyncRequest = null;    
    private final AtomicBoolean running = new AtomicBoolean(false);    
    
    // Constructor
    public CallCenterStatisticsRest(HttpClientWrapper httpClient, URI uri) {
        super(httpClient, uri);
    }

    @Override
    public void rebind(HttpClientWrapper httpClient, URI uri) {
        super.rebind(httpClient, uri);

        // The request in progress is lost with the previous session, it will never complete
        StatAsyncRequest lostRequest = currentAsyncRequest;
        currentAsyncRequest = null;
        if (lostRequest != null) {
            lostRequest.getPromise().completeExceptionally(new O2GRuntimeException("Session lost while getting statistics"));
        }
        running.set(false);
    }

    @Override
    public Requester createRequester(String id, Language language, ZoneOffset timezone, String[] agents) {
    	
    	if (logger.isDebugEnabled()) {
    		logger.debug("createRequester() called with: id={}, language={}, timezone={}, agents", 
    				id, language, timezone, Arrays.toString(agents));
    	}

        URI uriPost = URIBuilder.appendPath(uri, "scope");

        Supervised[] supervised = Arrays.stream(AssertUtil.requireNotEmpty(agents, "agents")).map(Supervised::new)
                .toArray(Supervised[]::new);

        RequesterImpl requester = new RequesterImpl(id, language, timezone);
        
        StatsScope statsScope = new StatsScope(AssertUtil.requireNotNull(requester, "requester"), supervised);

        String json = gson.toJson(statsScope);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

        HttpRequest request = HttpUtil.POST(uriPost, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        if (isSucceeded(response)) {
            return requester;
        }
        else {
            return null;
        }            
    }
    
    @Override
    public Requester createRequester(String id, Language language, String[] agents) {
        return this.createRequester(id, language, ZonedDateTime.now(ZoneId.systemDefault()).getOffset(), agents);
    }
    
    @Override
    public boolean deleteRequester(Requester requester) {
    	
    	if (logger.isDebugEnabled()) {
    		logger.debug("deleteRequester() called with: deleteRequester={}", requester);
    	}

        URI uriDelete = URIBuilder.appendPath(uri, "scope", URIBuilder.pathSegment(AssertUtil.requireNotNull(requester, "requester").getId()));

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
         
        return isSucceeded(response);
    }

    @Override
    public Requester getRequester(String requesterId) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getRequester() called with: requesterId={}", requesterId);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(requesterId, "requesterId")));

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        
        return getResult(response, RequesterImpl.class);
    }

    @Override
    public Context createContext(Requester requester, String label, String description, Filter filter) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("createContext() called with: requester={}, label={}, description={}, filter=...", 
    				requester, label, description);
    	}

        URI uriPost = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(requester, "requester").getId()),
                "ctx");

        AssertUtil.requireNotNull(filter, "filter");

        StatsFilter statsFilter = StatsFilter.of(filter);

        StatsContext statContext = new StatsContext(requester.getId(), label, description, statsFilter);

        String json = gson.toJson(statContext);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

        HttpRequest request = HttpUtil.POST(uriPost, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        RespId respId = getResult(response, RespId.class);
        if (respId == null) {
            return null;
        }
        else {
            ContextImpl context = new ContextImpl(respId.id, requester.getId());
            context.setDescription(description);
            context.setLabel(label);
            context.setFilter(filter);
            
            return context;
        }
    }

    @Override
    public Collection<Context> getContexts(Requester requester) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getContexts() called with: requester={}", requester);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(requester, "requester").getId()),
                "ctx");

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        
        StatsContexts contexts = getResult(response, StatsContexts.class);
        if ((contexts == null) || (contexts.contexts == null)) {
            return null;
        }
        else {
            return unmodifiableOrEmpty(contexts.contexts.stream()
                    .collect(Collectors.toList()));
        }
    }

    @Override
    public boolean deleteContexts(Requester requester) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("deleteContexts() called with: requester={}", requester);
    	}

        URI uriDelete = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(requester, "requester").getId()),
                "ctx");

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public Context getContext(Requester requester, String contextId) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getContext() called with: requester={}, contextId={}", requester, contextId);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(requester, "requester").getId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(contextId, "contextId")));

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        
        return getResult(response, ContextImpl.class);
    }

    @Override
    public boolean deleteContext(Context context) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("deleteContext() called with: context={}", context);
    	}

        URI uriDelete = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()));

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public boolean updateContext(Context context) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("updateContext() called with: context={}", context);
    	}

        URI uriPut = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()));

        Filter filter = context.getFilter();
        
        StatsFilter statsFilter = StatsFilter.of(filter);

        StatsContext statContext = new StatsContext(context.getRequesterId(), context.getLabel(), context.getDescription(), statsFilter);

        String json = gson.toJson(statContext);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

        HttpRequest request = HttpUtil.PUT(uriPut, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public StatisticsData getData(Context context, DateRange range) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getData() called with: context={}, range={}", context, range);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "days/data"
                );

        AssertUtil.requireNotNull(range, "range");
        uriGet = URIBuilder.appendQuery(uriGet, "begindate", range.getFrom().format(DATE_FORMATTER));
        uriGet = URIBuilder.appendQuery(uriGet, "enddate", range.getTo().format(DATE_FORMATTER));
        uriGet = URIBuilder.appendQuery(uriGet, "format", "json");

        if (context.hasShortHeaders()) {
        	uriGet = URIBuilder.appendQuery(uriGet, "shortHeader");
        }

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());            
        return getResult(response, StatisticsData.class);
    }

    
    private Path saveInDirectory(CompletableFuture<HttpResponse<byte[]>> response, Path directory) throws IOException {
        byte[] compressed = asByteArray(response);
        
        if (compressed == null) {
            throw new IOException("Unable to download the statistics.");
        }
        Map<String, byte[]> zipContent = CompressionUtil.unzip(compressed);
        if (zipContent.isEmpty()) {
            throw new IOException("The statistics archive is empty.");
        }
         
        // Ensure directory exist
        Files.createDirectories(directory);
        
        String fileName = zipContent.keySet().iterator().next();
        Path filePath = FileUtil.withTimestamp(directory, fileName);
        
        Files.write(filePath, zipContent.get(fileName));
        
        return filePath;
    }
    
    
    // Convenient method to adapt slot type
    private String getSlotType(TimeInterval timeInterval) {
        
        if (timeInterval == TimeInterval.HOUR) {
            return "anHour";
        }
        else if (timeInterval == TimeInterval.HALF_HOUR) {
            return "halfAnHour";
        }
        else {
            return "aQuarterOfAnHour";
        }
    }
    
    
    @Override
    public StatisticsData getData(Context context, LocalDate date, TimeInterval timeInterval) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getData() called with: context={}, date={}, timeInterval={}", context, date, timeInterval);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "oneday/data"
                );

        
        uriGet = URIBuilder.appendQuery(uriGet, "date", AssertUtil.requireNotNull(date, "date").atStartOfDay().format(DATE_FORMATTER));
        if (timeInterval != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "slotType", getSlotType(timeInterval));            
        }
        uriGet = URIBuilder.appendQuery(uriGet, "format", "json");
        if (context.hasShortHeaders()) {
        	uriGet = URIBuilder.appendQuery(uriGet, "shortHeader");
        }

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());            
        return getResult(response, StatisticsData.class);
    }

    @Override
    public StatisticsData getData(Context context, LocalDate date) {
        return this.getData(context, date, null);
    }

    @Override
    public StatisticsData getData(Context context) {
        return this.getData(context, LocalDate.now(), null);
    }


    @Override
    public boolean cancelRequest(Context context) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("cancelRequest() called with: context={}", context);
    	}

        URI uriDelete = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "data/request");

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public CompletableFuture<Path> getFileData(Context context, DateRange range, Format format, Path directory,
            ProgressCallback progressCallback) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getFileData() called with: context={}, range={}, format={}, directory={}", 
    				context, range, format, directory);
    	}

        try {
            // Control the access
            if (!running.compareAndSet(false, true)) {
                throw new IllegalStateException("A statistic request is already in progress");
            }
            
            // There is a unique request in progress, we can go
            currentAsyncRequest = new StatAsyncRequest(
                    AssertUtil.requireNotNull(directory, "directory"), 
                    progressCallback);
            
            URI uriGet = URIBuilder.appendPath(
                    uri, 
                    "scope", 
                    URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                    "ctx",
                    URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                    "days/data"
                    );
    
            AssertUtil.requireNotNull(range, "range");
            uriGet = URIBuilder.appendQuery(uriGet, "begindate", range.getFrom().format(DATE_FORMATTER));
            uriGet = URIBuilder.appendQuery(uriGet, "enddate", range.getTo().format(DATE_FORMATTER));
            
            if (format == Format.CSV) {
                uriGet = URIBuilder.appendQuery(uriGet, "format", "csv");
            }
            else if (format == Format.EXCEL) {
                uriGet = URIBuilder.appendQuery(uriGet, "format", "xls");
            }
            uriGet = URIBuilder.appendQuery(uriGet, "async", "true");
            
            HttpRequest request = HttpUtil.GET(uriGet);
            CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

            CompletableFuture<Path> promise = currentAsyncRequest.getPromise();
            if (!isSucceeded(response)) {
                promise.completeExceptionally(new O2GRuntimeException("Error while getting statistics"));
            }
            
            return promise;
        }
        catch (Exception e) {
            CompletableFuture<Path> failed = new CompletableFuture<>();
            failed.completeExceptionally(new IllegalStateException("A statistic request is already in progress"));
            return failed;
        }
    }
    
    @Override
    public CompletableFuture<Path> getFileData(Context context, LocalDate date, TimeInterval timeInterval,
            Format format, Path directory, ProgressCallback progressCallback) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getFileData() called with: context={}, date={}, timeInterval={}, format={}, directory={}", 
    				context, date, timeInterval, format, directory);
    	}
        
        try {
            // Control the access
            if (!running.compareAndSet(false, true)) {
                throw new IllegalStateException("A statistic request is already in progress");
            }
            
            // There is a unique request in progress, we can go
            currentAsyncRequest = new StatAsyncRequest(
                    AssertUtil.requireNotNull(directory, "directory"), 
                    progressCallback);
    
            // First step is to send the request
            URI uriGet = URIBuilder.appendPath(
                    uri, 
                    "scope", 
                    URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                    "ctx",
                    URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                    "oneday/data"
                    );
            
            uriGet = URIBuilder.appendQuery(uriGet, "date", AssertUtil.requireNotNull(date, "date").atStartOfDay().format(DATE_FORMATTER));
            if (timeInterval != null) {
                uriGet = URIBuilder.appendQuery(uriGet, "slotType", getSlotType(timeInterval));            
            }
    
            if (format == Format.CSV) {
                uriGet = URIBuilder.appendQuery(uriGet, "format", "csv");
            }
            else if (format == Format.EXCEL) {
                uriGet = URIBuilder.appendQuery(uriGet, "format", "xls");
            }
            uriGet = URIBuilder.appendQuery(uriGet, "async", "true");
    
            HttpRequest request = HttpUtil.GET(uriGet);
            CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

            CompletableFuture<Path> promise = currentAsyncRequest.getPromise();
            if (!isSucceeded(response)) {
                promise.completeExceptionally(new O2GRuntimeException("Error while getting statistics"));
            }
            
            return promise;
        }
        catch (Exception e) {
            CompletableFuture<Path> failed = new CompletableFuture<>();
            failed.completeExceptionally(new IllegalStateException("A statistic request is already in progress"));
            return failed;
        }
    }

    @Override
    public CompletableFuture<Path> getFileData(Context context, LocalDate date, Format format, Path directory,
            ProgressCallback progressCallback) {        
        return this.getFileData(context, date, null, format, directory, progressCallback);
    }    
    
    @Override
    public CompletableFuture<Path> getFileData(Context context, Format format, Path directory,
            ProgressCallback progressCallback) {
        return this.getFileData(context, LocalDate.now(), null, format, directory, progressCallback);
    }    
    
    private void downloadFile(String fileUri, Path directory, CompletableFuture<Path> promise) {
        
        try {
            URI uriGet = URIBuilder.appendPath(URIBuilder.getBaseUri(uri), fileUri);
            HttpRequest request = HttpUtil.GET(uriGet);

            Path filePath = saveInDirectory(httpClient.sendAsync(request, BodyHandlers.ofByteArray()), directory);
            promise.complete(filePath);
        }
        catch (Exception e) {
            // Error, exception in promise
            promise.completeExceptionally(e);
        }
    }
    
    
    @Override
    public void onAcdStatsProgress(OnAcdStatsProgressEvent e) {
        
        O2GProgressStep step = e.getStep();
        if (step == O2GProgressStep.COLLECT) {
            if (currentAsyncRequest != null) {
                currentAsyncRequest.reportProgress(ProgressStep.COLLECTING, e.getNbTotObjects(), e.getNbProcessedObjects());
            }        
        }
        else if (step == O2GProgressStep.PROCESSED) {
            if (currentAsyncRequest != null) {
                // Force a 100% value
                currentAsyncRequest.reportProgress(ProgressStep.PROCESSED, 1, 1);
            }                    
        }        
        else if (step == O2GProgressStep.FORMATED) {
            if (currentAsyncRequest != null) {
                // Force a 100% value
                currentAsyncRequest.reportProgress(ProgressStep.FORMATED, 1, 1);
                
                downloadFile(e.getFullResPath(), currentAsyncRequest.getDirectory(), currentAsyncRequest.getPromise());
                
                running.set(false);
            }        
        }
        else if (step == O2GProgressStep.CANCELLED) {

            if (currentAsyncRequest != null) {
                currentAsyncRequest.getPromise().cancel(true);
                
                currentAsyncRequest = null;
            }
                        
            running.set(false);
        }
        else if (step == O2GProgressStep.ERROR) {

            if (currentAsyncRequest != null) {
                currentAsyncRequest.getPromise().completeExceptionally(new O2GRuntimeException("Error while getting statistics"));
                
                currentAsyncRequest = null;
            }

            running.set(false);
        }
    }

    @Override
    public ScheduledReport createScheduledReport(
                Context context, 
                String id, 
                String description,
                ReportObservationPeriod observationPeriod, 
                Recurrence recurrence, 
                Format format,
                String[] recipients) {
        
    	if (logger.isDebugEnabled()) {
    		logger.debug("createScheduledReport() called with: context={}, date={}, id={}, description={}, observationPeriod={}, recurrence={}, format={}, recipients={}", 
    				context, id, description, observationPeriod, recurrence, format, Arrays.toString(recipients));
    	}

        URI uriPost = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule");

        if ((recipients == null) || (recipients.length < 1)) {
            throw new IllegalArgumentException("'recipients' must be non null and not empty");
        }
        
        StatsSchedule statSchedule = new StatsSchedule(
                AssertUtil.requireNotEmpty(id, "id"),
                description,
                AssertUtil.requireNotNull(observationPeriod, "observationPeriod"),
                ReportFrequency.from(AssertUtil.requireNotNull(recurrence, "recurrence")),
                AssertUtil.requireNotNull(format, "format"),
                recipients
                );

        String json = gson.toJson(statSchedule);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

		HttpRequest request = HttpUtil.POST(uriPost, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        RespId respId = getResult(response, RespId.class);
        if (respId == null) {
            return null;
        }
        else {
            return new ScheduledReportImpl(context, respId.id, description, observationPeriod, recurrence, format, recipients);
        }
    }


    @Override
    public ScheduledReport createScheduledReport(Context context, String id, String description,
            ReportObservationPeriod observationPeriod, Format format, String[] recipients) {
        
    	if (logger.isDebugEnabled()) {
    		logger.debug("createScheduledReport() called with: context={}, description={}, observationPeriod={}, format={}, recipients={}", 
    				context, observationPeriod, format, Arrays.toString(recipients));
    	}

    	URI uriPost = URIBuilder.appendPath( 
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule");

        if ((recipients == null) || (recipients.length < 1)) {
            throw new IllegalArgumentException("'recipients' must be non null and not empty");
        }
        
        StatsSchedule statSchedule = new StatsSchedule(
                AssertUtil.requireNotEmpty(id, "id"),
                description,
                AssertUtil.requireNotNull(observationPeriod, "observationPeriod"),
                ReportFrequency.asOnce(),
                AssertUtil.requireNotNull(format, "format"),
                recipients
                );

        String json = gson.toJson(statSchedule);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

        HttpRequest request = HttpUtil.POST(uriPost, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        RespId respId = getResult(response, RespId.class);
        if (respId == null) {
            return null;
        }
        else {
            return new ScheduledReportImpl(context, respId.id, description, observationPeriod, null, format, recipients);
        }
    }    

    @Override
    public boolean deleteScheduledReport(ScheduledReport report) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("deleteScheduledReport() called with: report={}", report);
    	}

        Context context = AssertUtil.requireNotNull(report, "report").getContext();
        
        URI uriDelete = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule",
                URIBuilder.pathSegment(report.getId()));

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }
    
    @Override
    public Collection<ScheduledReport> getScheduledReports(Context context) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getScheduledReports() called with: context={}", context);
    	}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule");

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        ScheduledReports schedules = getResult(response, ScheduledReports.class);
        if ((schedules == null) || (schedules.schedules == null)) {
            return null;
        }
        else {
            schedules.schedules.forEach(report -> report.setContext(context));

            return unmodifiableOrEmpty(schedules.schedules.stream()
                    .collect(Collectors.toList()));
        }
    }

    @Override
    public boolean setScheduledReportEnabled(ScheduledReport report, boolean enabled) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("setScheduledReportEnabled() called with: report={}, enabled={}", report, enabled);
    	}

        Context context = AssertUtil.requireNotNull(report, "report").getContext();
        
        URI uriPost = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule",
                URIBuilder.pathSegment(report.getId()),
                "enable");
        
        uriPost = URIBuilder.appendQuery(uriPost, "enable", String.valueOf(enabled));

        HttpRequest request = HttpUtil.POST(uriPost);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public ScheduledReport getScheduledReport(Context context, String scheduleReportId) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getScheduledReport() called with: context={}, scheduleReportId={}", context, scheduleReportId);
    	}
    	
        URI uriGet = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule",
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(scheduleReportId, "scheduleReportId")));
        
        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        ScheduledReportImpl report = getResult(response, ScheduledReportImpl.class);
        if (report == null) {
            return null;
        }
        
        report.setContext(context);
        return report;
    }

    @Override
    public boolean updateScheduledReport(ScheduledReport report) {
    	if (logger.isDebugEnabled()) {
    		logger.debug("getScheduledReport() called with: report={}", report);
    	}

    	Context context = AssertUtil.requireNotNull(report, "report").getContext();
        
        URI uriPut = URIBuilder.appendPath(
                uri, 
                "scope", 
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getRequesterId()),
                "ctx",
                URIBuilder.pathSegment(AssertUtil.requireNotNull(context, "context").getId()),
                "schedule",
                URIBuilder.pathSegment(report.getId()));

        ReportFrequency frequency;
        if (report.isOnce()) {
            frequency = ReportFrequency.asOnce();
        }
        else {
            frequency = ReportFrequency.from(report.getRecurrence());
        }
        
        Collection<String> recipients = report.getRecipients();
        if ((recipients == null) || (recipients.size() < 1)) {
            throw new IllegalArgumentException("'recipients' must be non null and not empty");
        }
        
        StatsSchedule statSchedule = new StatsSchedule(
                report.getId(),
                report.getDescription(),
                report.getObservationPeriod(),
                frequency,
                report.getFormat(),
                recipients.toArray(new String[0])
                );
        
        String json = gson.toJson(statSchedule);

		if (logger.isDebugEnabled()) {
			logger.debug("Request=: {}", json);
		}

        HttpRequest request = HttpUtil.PUT(uriPut, json);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }
}
