package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.warehouse.common.exception.BusinessException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

class AttachmentStorageTest {
    @TempDir Path directory;
    @Test @SuppressWarnings({"unchecked","rawtypes"})
    void newSecretKeyUsesApiKeyHeaderWithoutPretendingToBeAJwt() throws Exception {
        HttpClient client=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn(new byte[]{1,2,3});
        doReturn(response).when(client).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
        var storage=new AttachmentStorage("supabase",directory.toString(),"https://demo.supabase.co",
                "sb_secret_test-only","warehouse-attachments",client);
        String path="inbound/1/12345678-1234-1234-1234-123456789abc.png";
        String key=storage.store(path,new MockMultipartFile("file","photo.png","image/png",new byte[]{1,2,3}),"image/png");
        assertArrayEquals(new byte[]{1,2,3},storage.load(key).getContentAsByteArray());
        var requests=ArgumentCaptor.forClass(HttpRequest.class);
        verify(client,times(2)).send(requests.capture(),any(HttpResponse.BodyHandler.class));
        for (HttpRequest request : requests.getAllValues()) {
            assertEquals("sb_secret_test-only",request.headers().firstValue("apikey").orElseThrow());
            assertTrue(request.headers().firstValue("Authorization").isEmpty());
            assertEquals("/storage/v1/object/warehouse-attachments/"+path,request.uri().getPath());
        }
    }
    @Test void localStorageWorksWithoutCloudCredentialsAndRejectsTraversal() throws Exception {
        var storage=new AttachmentStorage("local",directory.toString(),"","","warehouse-attachments");
        var file=new MockMultipartFile("file","photo.png","image/png",new byte[]{1,2,3});
        String key=storage.store("inbound/1/photo.png",file,"image/png");
        assertEquals("inbound/1/photo.png",key);
        assertArrayEquals(new byte[]{1,2,3},storage.load(key).getContentAsByteArray());
        assertThrows(BusinessException.class,()->storage.load("../outside.png"));
    }
    @Test @SuppressWarnings({"unchecked","rawtypes"})
    void privateCloudStorageKeepsAKeyNotAPublicUrlAndDownloadsThroughBackend() throws Exception {
        HttpClient client=mock(HttpClient.class);HttpResponse response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);when(response.body()).thenReturn(new byte[]{1,2,3});
        doReturn(response).when(client).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
        var storage=new AttachmentStorage("supabase",directory.toString(),"https://demo.supabase.co","test-key","warehouse-attachments",client);
        String path="inbound/1/12345678-1234-1234-1234-123456789abc.png";
        String key=storage.store(path,new MockMultipartFile("file","photo.png","image/png",new byte[]{1,2,3}),"image/png");
        assertEquals("supabase:"+path,key);
        assertArrayEquals(new byte[]{1,2,3},storage.load(key).getContentAsByteArray());
        var requests=ArgumentCaptor.forClass(HttpRequest.class);
        verify(client,times(2)).send(requests.capture(),any(HttpResponse.BodyHandler.class));
        assertEquals("POST",requests.getAllValues().get(0).method());
        assertEquals("GET",requests.getAllValues().get(1).method());
        assertEquals("Bearer test-key",requests.getValue().headers().firstValue("Authorization").orElseThrow());
        assertFalse(requests.getValue().uri().getPath().contains("/public/"));
        assertThrows(BusinessException.class,()->storage.load("supabase:../../other-file"));
        when(response.statusCode()).thenReturn(404);
        assertEquals("ATTACHMENT_NOT_FOUND",assertThrows(BusinessException.class,()->storage.load(key)).getCode());
    }
}
