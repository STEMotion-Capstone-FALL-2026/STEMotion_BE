package com.stemotion.domain.review.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.integration.client.RenderServiceClient;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CommentAttachmentsTest {

    private final RenderServiceClient worker = mock(RenderServiceClient.class);
    private final CommentAttachments attachments = new CommentAttachments(worker);

    public static byte[] zip(String... entries) {
        try (var out = new ByteArrayOutputStream(); var zip = new ZipOutputStream(out)) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.write("x".getBytes());
                zip.closeEntry();
            }
            zip.finish();
            return out.toByteArray();
        } catch (java.io.IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    @Test
    void acceptsTheFourKindsAndTakesTheTypeFromTheFileNotFromTheBrowser() {
        record Case(String name, byte[] bytes, String type) {}
        for (Case c : new Case[] {
            new Case("Góp ý.docx", zip("[Content_Types].xml", "word/document.xml"),
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            new Case("Phiếu.PDF", "%PDF-1.7 ...".getBytes(), "application/pdf"),
            new Case("cảnh 3.png", new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0}, "image/png"),
            new Case("ảnh.jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}, "image/jpeg")}) {
            var stored = attachments.with(file(c.name(), c.bytes()), a -> a);
            assertThat(stored.name()).isEqualTo(c.name());
            assertThat(stored.type()).isEqualTo(c.type());
            assertThat(stored.size()).isEqualTo(c.bytes().length);
            assertThat(stored.key()).matches("[0-9a-f-]{36}\\.(docx|pdf|png|jpeg)");
            verify(worker).storeAttachment(stored.key(), c.bytes());
        }
    }

    @Test
    void refusesOtherKindsAndFilesThatOnlyCarryTheRightName() {
        for (var bad : new MockMultipartFile[] {
            file("chay.exe", "MZ".getBytes()), file("khong-duoi", "%PDF-".getBytes()), file("bang.xlsx", zip("xl/workbook.xml")),
            file("gia.pdf", "MZ not a pdf".getBytes()), file("gia.docx", zip("xl/workbook.xml")),
            file("macro.docx", zip("word/document.xml", "word/vbaProject.bin")), file("trang.svg", "<svg/>".getBytes())}) {
            assertThatThrownBy(() -> attachments.with(bad, a -> a)).as(bad.getOriginalFilename())
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ATTACHMENT_TYPE"));
        }
        assertThatThrownBy(() -> attachments.with(file("trong.pdf", new byte[0]), a -> a))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ATTACHMENT_EMPTY"));
        assertThatThrownBy(() -> attachments.with(file("lon.pdf", new byte[(int) CommentAttachments.MAX_BYTES + 1]), a -> a))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("FILE_TOO_LARGE"));
        verify(worker, never()).storeAttachment(anyString(), any());
    }

    @Test
    void aRefusedCommentTakesItsFileWithItAndAFailedUploadWritesNoComment() {
        var pdf = file("a.pdf", "%PDF-1.4".getBytes());
        assertThatThrownBy(() -> attachments.with(pdf, a -> { throw ApiException.conflict("locked"); }))
            .hasMessage("locked");
        verify(worker).removeAttachment(anyString());

        doThrow(new IllegalStateException("off")).when(worker).storeAttachment(anyString(), any());
        var written = new java.util.concurrent.atomic.AtomicBoolean();
        assertThatThrownBy(() -> attachments.with(pdf, a -> { written.set(true); return a; })).hasMessage("off");
        assertThat(written).isFalse();
    }

    @Test
    void keepsOnlyTheNameOfTheFile() {
        assertThat(CommentAttachments.safeName("C:\\Users\\a\\Góp ý: cảnh 2?.pdf")).isEqualTo("Góp ý cảnh 2 .pdf".replace(" .pdf", ".pdf"));
        assertThat(CommentAttachments.safeName("../../etc/x.pdf")).isEqualTo("x.pdf");
        assertThat(CommentAttachments.safeName(".pdf")).isEqualTo("tep-dinh-kem.pdf");
        assertThat(CommentAttachments.safeName("a\r\nb\u202Efdp.pdf")).isEqualTo("a b fdp.pdf");
        assertThat(CommentAttachments.safeName("x".repeat(400) + ".docx")).hasSize(155).endsWith(".docx");
    }
}
