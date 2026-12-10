package org.dromara.traffic;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@org.springframework.context.annotation.Profile("traffic")
@Component
public class EvidenceStore {
    static final int MAX_BYTES = 8 * 1024 * 1024;
    private final Path directory;

    public EvidenceStore(TrafficProperties properties) {
        directory = properties.evidenceDirectory().toAbsolutePath();
    }

    public String save(byte[] bytes) throws IOException {
        String extension = imageType(bytes);
        try {
            String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) + extension;
            Path target = directory.resolve(id);
            if (!Files.isRegularFile(target)) {
                Files.createDirectories(directory);
                Path temporary = Files.createTempFile(directory, "upload-", ".part");
                try {
                    Files.write(temporary, bytes);
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
            return id;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public byte[] bytes(String image) throws IOException {
        return Files.readAllBytes(path(image));
    }

    public ResponseEntity<FileSystemResource> response(String image) {
        Path file = path(image);
        if (!Files.isRegularFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "图片文件不存在");
        }
        return ResponseEntity.ok()
            .header("Cache-Control", "private, no-store")
            .header("X-Content-Type-Options", "nosniff")
            .contentType(image.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
            .body(new FileSystemResource(file));
    }

    private Path path(String image) {
        if (image == null || !image.matches("[a-f0-9]{64}\\.(jpg|png)")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "尚无证据图片");
        }
        return directory.resolve(image);
    }

    private String imageType(byte[] bytes) {
        if (bytes.length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "图片超过 8 MiB");
        }
        if (bytes.length >= 8 && (bytes[0] & 255) == 137 && bytes[1] == 80 && bytes[2] == 78 && bytes[3] == 71
            && bytes[4] == 13 && bytes[5] == 10 && bytes[6] == 26 && bytes[7] == 10) {
            return ".png";
        }
        if (bytes.length >= 4 && (bytes[0] & 255) == 255 && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255) {
            return ".jpg";
        }
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "只接收 JPEG 或 PNG 图片");
    }
}
