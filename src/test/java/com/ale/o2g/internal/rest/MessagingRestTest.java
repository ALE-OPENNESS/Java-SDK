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

import java.util.concurrent.Flow;

import java.util.concurrent.CompletableFuture;

import java.util.Map;

import java.util.List;

import java.util.ArrayList;

import java.nio.file.Files;

import java.nio.ByteBuffer;

import java.net.http.HttpResponse;

import java.net.http.HttpRequest;

import java.net.http.HttpHeaders;

import static org.junit.jupiter.api.Assertions.assertNull;

import static org.junit.jupiter.api.Assertions.assertFalse;

import static org.mockito.Mockito.when;

import static org.mockito.Mockito.mock;

import static org.mockito.ArgumentMatchers.any;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Collection;

import org.junit.jupiter.api.Test;

import com.ale.o2g.test.AbstractRestServiceTest;
import com.ale.o2g.types.messaging.MailBox;
import com.ale.o2g.types.messaging.MailBoxInfo;
import com.ale.o2g.types.messaging.VoiceMessage;



class MessagingRestTest extends AbstractRestServiceTest<MessagingRest> {

    protected MessagingRestTest() {
        super(MessagingRest.class, "https://o2g/rest/api/messaging");
    }

    @Test
    void testGetMailBoxes() throws Exception {

        defineResponse(200, "{ "
        		+ "\"mailboxes\": [{"
        			+ "\"id\": \"VM4645_M\""
        		+ "}] "
        	+ "}"
        );

        Collection<MailBox> result = service.getMailBoxes();

        assertCalledWith(GET, "/");
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("VM4645_M", result.iterator().next().getId());
    }

    @Test
    void testGetMailBoxesWithLogin() throws Exception {

        defineResponse(200, "{ \"mailboxes\": [] }");

        Collection<MailBox> result = service.getMailBoxes("oxe1000");

        assertCalledWith(GET, "?loginName=oxe1000");
        assertNotNull(result);
    }

    @Test
    void testGetMailBoxInfoWithPassword() throws Exception {

        defineResponse(200, "{\"totalVoiceMsg\":2}");

        MailBoxInfo result = service.getMailBoxInfo("VM4645_M", "1234");

        assertCalledWith(POST, "/VM4645_M", "{\"password\":\"1234\"}");

        assertNotNull(result);
        assertEquals(2, result.getTotalVoiceMsg());
    }

    @Test
    void testGetMailBoxInfoWithUserPassword() throws Exception {

        defineResponse(200, "{\"totalVoiceMsg\":2}");

        MailBoxInfo result = service.getMailBoxInfo("VM4645_M", null);

        assertCalledWith(POST, "/VM4645_M?withUserPwd");
        assertNotNull(result);
    }

    @Test
    void testGetVoiceMessages() throws Exception {

        defineResponse(200, "{ \"voicemails\": [] }");

        Collection<VoiceMessage> result = service.getVoiceMessages("VM4645_M", true, 5, 10, "oxe1000");

        assertCalledWith(GET,
                "/VM4645_M/voicemails?loginName=oxe1000&offset=5&limit=10&newOnly=true");

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void testDeleteVoiceMessages() throws Exception {

        defineResponse(200, "");

        boolean result = service.deleteVoiceMessages("VM4645_M", new String[] {"v1", "v2"}, "oxe1000");

        assertCalledWith(DELETE, "/VM4645_M/voicemails?loginName=oxe1000&msgIds=v1%2Cv2");

        assertTrue(result);
    }

    @Test
    void testDeleteVoiceMessage() throws Exception {

        defineResponse(200, "");

        boolean result = service.deleteVoiceMessage("VM4645_M", "v1");

        assertCalledWith(DELETE, "/VM4645_M/voicemails/v1");

        assertTrue(result);
    }

    @Test
    void testDownloadVoiceMessageWithPath() throws Exception {

        defineResponse(200, "");

        // Inject a mock downloader that just returns a fake path
        Path fakePath = Path.of("mockedFile.wav");
        service.fileDownloader = (wavPath, response) -> fakePath;

        Path result = service.downloadVoiceMessage("VM4645_M", "v1", "C://tmp/message.wav");

        assertCalledWith(GET, "/VM4645_M/voicemails/v1");
        assertEquals(fakePath, result);
    }

    @Test
    void testAcknowledgeVoiceMessage() throws Exception {

        defineResponse(200, "");

        boolean result = service.acknowledgeVoiceMessage("VM4645_M", "v1");

        assertRequest()
                .method(GET)
                .uri("/VM4645_M/voicemails/v1")
                .header("Range", "bytes=0-1");
        assertTrue(result);
    }

    @Test
    void testAcknowledgeVoiceMessageWithLogin() throws Exception {

        defineResponse(200, "");

        boolean result = service.acknowledgeVoiceMessage("VM4645_M", "v1", "oxe1000");

        assertRequest()
                .method(GET)
                .uri("/VM4645_M/voicemails/v1?loginName=oxe1000")
                .header("Range", "bytes=0-1");
        assertTrue(result);
    }

    @Test
    void testAcknowledgeVoiceMessageFailure() throws Exception {

        defineResponse(404, "");

        boolean result = service.acknowledgeVoiceMessage("VM4645_M", "v1");

        assertCalledWith(GET, "/VM4645_M/voicemails/v1");
        assertEquals(false, result);
    }

    /** Answers as the HTTP client: the body is written in the file of the body handler */
    private List<Path> defineDownload(int status, String content, String contentDisposition) {
        List<Path> temporaryFiles = new ArrayList<>();
        when(httpClientMock.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenAnswer(i -> {
            HttpHeaders headers = HttpHeaders.of((contentDisposition == null) ? Map.of()
                    : Map.of("Content-Disposition", List.of(contentDisposition)), (a, b) -> true);
            HttpResponse.ResponseInfo info = mock(HttpResponse.ResponseInfo.class);
            HttpResponse.BodyHandler<Path> handler = i.getArgument(1);
            HttpResponse.BodySubscriber<Path> subscriber = handler.apply(info);
            subscriber.onSubscribe(mock(Flow.Subscription.class));
            subscriber.onNext(List.of(ByteBuffer.wrap(content.getBytes())));
            subscriber.onComplete();
            Path file = subscriber.getBody().toCompletableFuture().get();
            temporaryFiles.add(file);

            HttpResponse<Path> response = mock(HttpResponse.class);
            when(response.statusCode()).thenReturn(status);
            when(response.body()).thenReturn(file);
            when(response.headers()).thenReturn(headers);
            return CompletableFuture.completedFuture(response);
        });
        return temporaryFiles;
    }

    @Test
    void testDownloadVoiceMessageInFile(@TempDir Path dir) throws Exception {
        Path destination = Files.writeString(dir.resolve("message.wav"), "old");

        // The destination is kept if the download fails
        List<Path> temporaryFiles = defineDownload(404, "error", null);
        assertNull(service.downloadVoiceMessage("VM", "v1", destination.toString()));
        assertEquals("old", Files.readString(destination));
        assertFalse(Files.exists(temporaryFiles.get(0)));

        temporaryFiles = defineDownload(200, "voice", null);
        assertEquals(destination, service.downloadVoiceMessage("VM", "v1", destination.toString()));
        assertEquals("voice", Files.readString(destination));
        assertFalse(Files.exists(temporaryFiles.get(0)));
    }

    @Test
    void testDownloadVoiceMessageInDownloads(@TempDir Path dir) throws Exception {
        String home = System.getProperty("user.home");
        System.setProperty("user.home", dir.toString());
        try {
            List<Path> temporaryFiles = defineDownload(200, "voice", "attachment; filename=\"../../message.wav\"");
            Path downloads = dir.resolve("Downloads");
            assertEquals(downloads.resolve("message.wav"), service.downloadVoiceMessage("VM", "v1", null));
            assertEquals(downloads.resolve("message (1).wav"), service.downloadVoiceMessage("VM", "v1", null));
            for (Path file : temporaryFiles) {
                assertFalse(Files.exists(file));
            }
        }
        finally {
            System.setProperty("user.home", home);
        }
    }
}
