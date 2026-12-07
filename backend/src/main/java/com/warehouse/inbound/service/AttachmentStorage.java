package com.warehouse.inbound.service;

import com.warehouse.common.exception.BusinessException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Storage keys identify their backend, so switching providers does not reinterpret old keys. */
@Component
public class AttachmentStorage {
    private final String provider, url, key, bucket;
    private final Path root;
    private final HttpClient client;
    @org.springframework.beans.factory.annotation.Autowired
    public AttachmentStorage(@Value("${app.upload.provider:local}") String provider,
            @Value("${app.upload.root:./data/uploads}") String root,
            @Value("${app.upload.supabase.url:}") String url,
            @Value("${app.upload.supabase.key:}") String key,
            @Value("${app.upload.supabase.bucket:warehouse-attachments}") String bucket) {
        this(provider,root,url,key,bucket,HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }
    AttachmentStorage(String provider,String root,String url,String key,String bucket,HttpClient client) {
        this.client=client;
        this.provider=provider; this.root=Path.of(root).toAbsolutePath().normalize();
        this.url=url.replaceAll("/+$", ""); this.key=key; this.bucket=bucket;
        if (!provider.equals("local") && !provider.equals("supabase")) throw new IllegalArgumentException("Unsupported upload provider");
        if (provider.equals("supabase") && (!this.url.startsWith("https://") || key.isBlank() || !bucket.matches("[a-z0-9-]+")))
            throw new IllegalArgumentException("Supabase URL, server key and bucket are required");
    }
    public String store(String path, MultipartFile file, String contentType) throws IOException {
        if (provider.equals("local")) {
            Path target = localPath(path);
            Files.createDirectories(target.getParent()); file.transferTo(target);
            return path;
        }
        var request = remote(path).header("Content-Type", contentType).header("x-upsert", "false")
                .POST(HttpRequest.BodyPublishers.ofByteArray(file.getBytes())).build();
        int status = send(request).statusCode();
        if (status != 200 && status != 201) throw unavailable();
        return "supabase:" + path;
    }
    public Resource load(String storageKey) throws IOException {
        if (!storageKey.startsWith("supabase:")) {
            Resource resource = new UrlResource(localPath(storageKey).toUri());
            if (!resource.exists() || !resource.isReadable()) throw missing();
            return resource;
        }
        var response = send(remote(storageKey.substring(9)).GET().build());
        if (response.statusCode() == 404) throw missing();
        if (response.statusCode() != 200) throw unavailable();
        return new ByteArrayResource(response.body());
    }
    private Path localPath(String path) {
        Path target=root.resolve(path).normalize();
        if (!target.startsWith(root)) throw missing();
        return target;
    }
    private HttpRequest.Builder remote(String path) {
        if (!path.matches("inbound/[0-9]+/[a-f0-9-]+\\.(jpg|png|webp|pdf)") || url.isBlank() || key.isBlank()) throw missing();
        var request = HttpRequest.newBuilder(URI.create(url + "/storage/v1/object/" + bucket + "/" + path))
                .timeout(Duration.ofSeconds(30)).header("apikey", key);
        // New secret keys are opaque API keys, not JWT bearer tokens.
        if (!key.startsWith("sb_secret_")) request.header("Authorization", "Bearer " + key);
        return request;
    }
    private HttpResponse<byte[]> send(HttpRequest request) throws IOException {
        try { return client.send(request, HttpResponse.BodyHandlers.ofByteArray()); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Storage request interrupted",e); }
    }
    private BusinessException missing() { return new BusinessException(HttpStatus.NOT_FOUND,"ATTACHMENT_NOT_FOUND","Không tìm thấy file đính kèm"); }
    private BusinessException unavailable() { return new BusinessException(HttpStatus.BAD_GATEWAY,"FILE_STORE_UNAVAILABLE","Không kết nối được kho file, vui lòng thử lại"); }
}
