package com.stemotion.domain.review.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.integration.client.RenderServiceClient;
import lombok.RequiredArgsConstructor;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.Normalizer;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The one file a review note or a reply may carry: a Word document, a PDF or a picture. What the file
 * is, is decided by its first bytes and not only by its name. The bytes live with the render worker
 * (MinIO, or its disk); this API is the only way to them and checks project membership first.
 */
@Component
@RequiredArgsConstructor
public class CommentAttachments {

    public static final long MAX_BYTES = 10L * 1024 * 1024;

    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final Map<String, String> TYPES = Map.of(
        "docx", DOCX, "pdf", "application/pdf", "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg");

    private final RenderServiceClient worker;

    /** What is kept with the comment. */
    public record Attachment(String name, String type, long size, String key) {}

    /**
     * Stores the file and then writes the comment. The upload happens before the transaction, so a slow
     * worker never holds a database connection; a comment that is refused takes its file with it.
     */
    public <T> T with(MultipartFile file, Function<Attachment, T> writeComment) {
        if (file == null) return writeComment.apply(null);
        byte[] bytes = read(file);
        String name = safeName(file.getOriginalFilename());
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!TYPES.containsKey(extension) || !matches(extension, bytes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ATTACHMENT_TYPE",
                "Chỉ gửi được tệp .docx, .pdf, .png, .jpg. Tệp \"" + name + "\" không đúng loại hoặc bị hỏng.");
        }
        var attachment = new Attachment(name, TYPES.get(extension), bytes.length, UUID.randomUUID() + "." + extension);
        worker.storeAttachment(attachment.key(), bytes);
        try {
            return writeComment.apply(attachment);
        } catch (RuntimeException refused) {
            worker.removeAttachment(attachment.key());
            throw refused;
        }
    }

    public byte[] read(String key) {
        return worker.readAttachment(key);
    }

    /** Best effort: a file left behind is unreachable, because nothing refers to it any more. */
    public void remove(String key) {
        if (key != null) worker.removeAttachment(key);
    }

    private static byte[] read(MultipartFile file) {
        if (file.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "ATTACHMENT_EMPTY", "Tệp đính kèm trống.");
        if (file.getSize() > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Tệp vượt quá 10 MB.");
        }
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw ApiException.badRequest("Không đọc được tệp đính kèm.");
        }
    }

    /** The name without any folder, control character or character Windows refuses, in composed form. */
    static String safeName(String original) {
        String name = Normalizer.normalize(original == null ? "" : original, Normalizer.Form.NFC);
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1)
            .replaceAll("[:*?\"<>|\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]+", " ").replaceAll("\\s+", " ").strip();
        int dot = name.lastIndexOf('.');
        String stem = dot < 0 ? name : name.substring(0, dot).strip();
        String extension = dot < 0 ? "" : name.substring(dot);
        if (stem.isEmpty()) stem = "tep-dinh-kem";
        return (stem.length() > 150 ? stem.substring(0, 150).strip() : stem) + extension;
    }

    private static boolean matches(String extension, byte[] b) {
        return switch (extension) {
            case "pdf" -> startsWith(b, '%', 'P', 'D', 'F', '-');
            case "png" -> startsWith(b, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
            case "jpg", "jpeg" -> startsWith(b, 0xFF, 0xD8, 0xFF);
            case "docx" -> startsWith(b, 'P', 'K', 3, 4) && isWord(b);
            default -> false;
        };
    }

    private static boolean startsWith(byte[] b, int... signature) {
        if (b.length < signature.length) return false;
        for (int i = 0; i < signature.length; i++) if ((b[i] & 0xFF) != signature[i]) return false;
        return true;
    }

    /** A zip with Word's main part and no macro project. Entry names only: nothing is unpacked. */
    private static boolean isWord(byte[] b) {
        try (var zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(b)).get()) {
            boolean macro = Collections.list(zip.getEntries()).stream()
                .anyMatch(entry -> entry.getName().toLowerCase(Locale.ROOT).endsWith("vbaproject.bin"));
            return !macro && zip.getEntry("word/document.xml") != null;
        } catch (IOException | IllegalArgumentException damaged) {
            return false;
        }
    }
}
