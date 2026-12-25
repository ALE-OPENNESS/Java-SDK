/*
* Copyright 2021 ALE International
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
import java.util.Arrays;
import java.util.Collection;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ale.o2g.MessagingService;
import com.ale.o2g.internal.util.AssertUtil;
import com.ale.o2g.internal.util.HttpClientWrapper;
import com.ale.o2g.internal.util.HttpUtil;
import com.ale.o2g.internal.util.URIBuilder;
import com.ale.o2g.types.messaging.MailBox;
import com.ale.o2g.types.messaging.MailBoxInfo;
import com.ale.o2g.types.messaging.VoiceMessage;

/**
 *
 */
public class MessagingRest extends AbstractRESTService implements MessagingService {
	final static Logger logger = LoggerFactory.getLogger(MessagingRest.class);

    static class MailBoxes {
        private Collection<MailBox> mailboxes;
    }

    static class VoicemailsList {
        public Collection<VoiceMessage> voicemails;
    }

    static record ConnectRequest(String password) {}
    
    public MessagingRest(HttpClientWrapper httpClient, URI uri) {
        super(httpClient, uri);
    }

    @Override
    public Collection<MailBox> getMailBoxes(String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("getMailBoxes() called with: loginName={}", loginName);
		}

        URI uriGet = uri;
        if (loginName != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "loginName", loginName);
        }

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        
        MailBoxes mailboxes = getResult(response, MailBoxes.class);
        if (mailboxes == null) {
            return null;
        }
        else {
            return unmodifiableOrEmpty(mailboxes.mailboxes);
        }
    }

    @Override
    public Collection<MailBox> getMailBoxes() {
        return this.getMailBoxes(null);
    }

    @Override
    public MailBoxInfo getMailBoxInfo(String mailBoxId, String password, String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("getMailBoxInfo() called with: mailBoxId={}, password={...}, loginName={}", mailBoxId, loginName);
		}

        URI uriPost = URIBuilder.appendPath(uri, URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailBoxId")));
        if (loginName != null) {
            uriPost = URIBuilder.appendQuery(uriPost, "loginName", loginName);
        }

        HttpRequest request;
        if (password != null) {
            String json = gson.toJson(new ConnectRequest(password));
            request = HttpUtil.POST(uriPost, json);
        }
        else {
            uriPost = URIBuilder.appendQuery(uriPost, "withUserPwd");
            request = HttpUtil.POST(uriPost);
        }
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());

        return getResult(response, MailBoxInfo.class);
    }

    @Override
    public MailBoxInfo getMailBoxInfo(String mailBoxId, String password) {
        return this.getMailBoxInfo(mailBoxId, password, null);
    }

    @Override
    public Collection<VoiceMessage> getVoiceMessages(String mailBoxId, boolean newOnly, Integer offset, Integer limit,
            String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("getMailBoxInfo() called with: mailBoxId={}, newOnly={}, offset={}, limit={}, loginName={}", 
					mailBoxId, newOnly, offset, limit, loginName);
		}
    	
        URI uriGet = URIBuilder.appendPath(uri, URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailboxId")), "voicemails");
        if (loginName != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "loginName", loginName);
        }
        
        if (offset != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "offset", String.valueOf(offset));
        }

        if (limit != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "limit", String.valueOf(limit));
        }

        if (newOnly) {
            uriGet = URIBuilder.appendQuery(uriGet, "newOnly", String.valueOf(newOnly));
        }

        HttpRequest request = HttpUtil.GET(uriGet);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        
        VoicemailsList voicemails = getResult(response, VoicemailsList.class);
        if (voicemails == null) {
            return null;
        }
        else {
            return unmodifiableOrEmpty(voicemails.voicemails);
        }
    }

    @Override
    public Collection<VoiceMessage> getVoiceMessages(String mailboxId, boolean newOnly, Integer offset, Integer limit) {
        return this.getVoiceMessages(mailboxId, newOnly, offset, limit, null);
    }

    @Override
    public Collection<VoiceMessage> getVoiceMessages(String mailboxId, boolean newOnly) {
        return this.getVoiceMessages(mailboxId, newOnly, null, null);
    }

    @Override
    public Collection<VoiceMessage> getVoiceMessages(String mailboxId) {
        return this.getVoiceMessages(mailboxId, false);
    }

    @Override
    public boolean deleteVoiceMessages(String mailBoxId, String[] msgIds, String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("deleteVoiceMessages() called with: mailBoxId={}, msgIds={}, loginName={}", 
					mailBoxId, Arrays.toString(msgIds), loginName);
		}

        URI uriDelete = URIBuilder.appendPath(uri, URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailboxId")), "voicemails");
        if (loginName != null) {
            uriDelete = URIBuilder.appendQuery(uriDelete, "loginName", loginName);
        }
        
        if (msgIds != null) {
            uriDelete = URIBuilder.appendQuery(uriDelete, "msgIds", String.join(",", msgIds));
        }        

        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public boolean deleteVoiceMessages(String mailboxId, String[] msgIds) {
        return this.deleteVoiceMessages(mailboxId, msgIds, null);
    }

    @Override
    public boolean deleteVoiceMessage(String mailBoxId, String voicemailId, String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("deleteVoiceMessage() called with: mailBoxId={}, voicemailId={}, loginName={}", 
					mailBoxId, voicemailId, loginName);
		}

        URI uriDelete = URIBuilder.appendPath(
                uri, 
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailboxId")), 
                "voicemails",
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(voicemailId, "voicemailId")));

        if (loginName != null) {
            uriDelete = URIBuilder.appendQuery(uriDelete, "loginName", loginName);
        }
        
        HttpRequest request = HttpUtil.DELETE(uriDelete);
        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public boolean deleteVoiceMessage(String mailboxId, String voicemailId) {
        return this.deleteVoiceMessage(mailboxId, voicemailId, null);
    }

    @Override
    public Path downloadVoiceMessage(String mailBoxId, String voicemailId, String wavPath, String loginName) throws IOException {
		if (logger.isDebugEnabled()) {
			logger.debug("downloadVoiceMessage() called with: mailBoxId={}, voicemailId={}, wavPath={}, loginName={}", 
					mailBoxId, voicemailId, wavPath, loginName);
		}

        URI uriGet = URIBuilder.appendPath(
                uri, 
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailboxId")), 
                "voicemails",
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(voicemailId, "voicemailId")));
        
        if (loginName != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "loginName", loginName);
        }
        
        HttpRequest request = HttpUtil.GET(uriGet);
        
        // The destination is only written once the download has succeeded
        Path temporaryFile = Files.createTempFile("vmsg", ".wav");
        try {
            CompletableFuture<HttpResponse<Path>> response = 
                    httpClient.sendAsync(request, BodyHandlers.ofFile(temporaryFile));

            return fileDownloader.download(wavPath, response);
        }
        finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    @Override
    public Path downloadVoiceMessage(String mailboxId, String voicemailId, String wavPath) throws IOException {
        return this.downloadVoiceMessage(mailboxId, voicemailId, wavPath, null);
    }

    @Override
    public boolean acknowledgeVoiceMessage(String mailBoxId, String voicemailId, String loginName) {
		if (logger.isDebugEnabled()) {
			logger.debug("acknowledgeVoiceMessage() called with: mailBoxId={}, voicemailId={}, loginName={}",
					mailBoxId, voicemailId, loginName);
		}

        URI uriGet = URIBuilder.appendPath(
                uri,
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(mailBoxId, "mailboxId")),
                "voicemails",
                URIBuilder.pathSegment(AssertUtil.requireNotEmpty(voicemailId, "voicemailId")));

        if (loginName != null) {
            uriGet = URIBuilder.appendQuery(uriGet, "loginName", loginName);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uriGet)
                .header("Range", "bytes=0-1")
                .GET()
                .build();

        CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(request, BodyHandlers.ofString());
        return isSucceeded(response);
    }

    @Override
    public boolean acknowledgeVoiceMessage(String mailboxId, String voicemailId) {
        return this.acknowledgeVoiceMessage(mailboxId, voicemailId, null);
    }

}
