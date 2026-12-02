package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class InboundAttachmentServiceTest {
    @TempDir
    Path tempDirectory;

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    @Test
    void listChecksCustomerOwnershipAndAllowsStaff() {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1, 0, 1, 1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of("id", 1L)));

        assertThrows(BusinessException.class, () -> service.list(3L, 4L, "owner@example.com", "CUSTOMER"));
        assertEquals(1, service.list(3L, 4L, "staff@example.com", "WAREHOUSE_STAFF").size());
        assertEquals(1, service.list(3L, 4L, "owner@example.com", "CUSTOMER").size());
    }

    @Test
    void uploadRejectsEmptyOversizedAndUnsupportedFiles() {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);

        assertThrows(BusinessException.class, () -> service.upload(3L, 4L, null, null, "staff@example.com"));
        assertThrows(
                BusinessException.class,
                () -> service.upload(3L, 4L, new MockMultipartFile("file", new byte[0]), null, "staff@example.com"));
        assertThrows(
                BusinessException.class,
                () -> service.upload(
                        3L, 4L,
                        new MockMultipartFile("file", "large.pdf", "application/pdf", new byte[10 * 1024 * 1024 + 1]),
                        null,
                        "staff@example.com"));
        assertThrows(
                BusinessException.class,
                () -> service.upload(
                        3L, 4L, new MockMultipartFile("file", "doc.txt", "text/plain", new byte[] {1}), null,
                        "staff@example.com"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void uploadStoresAcceptedContentTypesWithTheirExpectedExtension() {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(7L, 10L, 7L, 11L, 7L, 12L, 7L, 13L);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("id", 10L));

        for (String type : List.of("image/jpeg", "image/png", "image/webp", "application/pdf")) {
            var file = new MockMultipartFile("file", "upload", type, new byte[] {1, 2, 3});
            assertEquals(10L, service.upload(3L, 4L, file, "caption", "staff@example.com").get("id"));
        }

        verify(jdbc, org.mockito.Mockito.times(4)).update(
                eq("INSERT INTO inbound_item_attachments(receipt_item_id,original_file_name,storage_key,content_type,file_size_bytes,caption,uploaded_by) VALUES(?,?,?,?,?,?,?)"),
                eq(4L), eq("upload"), anyString(), anyString(), eq(3L), eq("caption"), any());
    }

    @Test
    void uploadReportsStorageFailureAndRejectsMissingActor() throws Exception {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(1L);
        when(file.getContentType()).thenReturn("image/png");
        when(file.getOriginalFilename()).thenReturn("photo.png");
        doThrow(new IOException("disk error")).when(file).transferTo(any(Path.class));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(7L);

        BusinessException failure = assertThrows(
                BusinessException.class, () -> service.upload(3L, 4L, file, null, "staff@example.com"));

        assertEquals("FILE_STORE_FAILED", failure.getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void downloadReturnsReadableFileAndReportsMissingAttachmentOrFile() throws Exception {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("storage_key", "inbound/3/file.pdf")),
                List.of(Map.of("storage_key", "inbound/3/missing.pdf")),
                List.of());
        Path attachmentPath = tempDirectory.resolve("inbound/3/file.pdf");
        Files.createDirectories(attachmentPath.getParent());
        Files.write(attachmentPath, new byte[] {1});

        Resource resource = service.download(3L, 4L, 9L, "staff@example.com", "WAREHOUSE_STAFF");

        assertNotNull(resource);
        assertThrows(BusinessException.class, () -> service.download(3L, 4L, 10L, "staff@example.com", "WAREHOUSE_STAFF"));
        assertThrows(BusinessException.class, () -> service.download(3L, 4L, 11L, "staff@example.com", "WAREHOUSE_STAFF"));
    }

    @Test
    void contentTypeUsesStoredTypeAndFallsBackForInvalidMime() {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn("application/pdf", "not a mime type", null);

        assertEquals("application/pdf", service.contentType(3L, 4L, 9L, "staff@example.com", "WAREHOUSE_STAFF").toString());
        assertEquals(
                "application/octet-stream",
                service.contentType(3L, 4L, 10L, "staff@example.com", "WAREHOUSE_STAFF").toString());
        assertThrows(BusinessException.class, () -> service.contentType(3L, 4L, 11L, "staff@example.com", "WAREHOUSE_STAFF"));
    }

    @Test
    void deleteRequiresExistingItemAndActiveAttachment() {
        InboundAttachmentService service = service();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0, 1, 1);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0, 1);

        assertThrows(BusinessException.class, () -> service.delete(3L, 4L, 9L));
        assertThrows(BusinessException.class, () -> service.delete(3L, 4L, 9L));
        service.delete(3L, 4L, 9L);
    }

    private InboundAttachmentService service() {
        return new InboundAttachmentService(jdbc, tempDirectory.toString());
    }
}
