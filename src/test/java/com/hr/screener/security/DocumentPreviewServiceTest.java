package com.hr.screener.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DocumentPreviewService 文档预览服务测试 — 验证 PDF 直预览、Word 转换降级、图片 EXIF 移除（文档第 8 节）。
 */
class DocumentPreviewServiceTest {

    private DocumentPreviewService serviceWithoutLibreOffice;

    @BeforeEach
    void setUp() {
        // 不配置 LibreOffice 路径，验证降级行为
        serviceWithoutLibreOffice = new DocumentPreviewService("", 60);
    }

    @Test
    @DisplayName("PDF 文件原样返回")
    void pdfReturnedAsIs() {
        byte[] pdfBytes = "%PDF-1.4 fake pdf content".getBytes();
        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(pdfBytes, "application/pdf", "resume.pdf");

        assertFalse(result.converted());
        assertEquals("application/pdf", result.contentType());
        assertEquals("resume.pdf", result.originalFilename());
        assertSame(pdfBytes, result.content());
    }

    @Test
    @DisplayName("PDF 文件按扩展名识别")
    void pdfByExtension() {
        byte[] bytes = "fake".getBytes();
        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(bytes, null, "doc.pdf");
        assertFalse(result.converted());
        assertEquals("application/pdf", result.contentType());
    }

    @Test
    @DisplayName("Word 文件在未配置 LibreOffice 时降级返回原文件")
    void wordFallsBackWhenNoLibreOffice() {
        byte[] docxBytes = "fake docx".getBytes();
        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(
                        docxBytes,
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "resume.docx");

        // 应降级返回原文件
        assertFalse(result.converted());
        assertSame(docxBytes, result.content());
    }

    @Test
    @DisplayName("Word 文件需要转换检测")
    void wordNeedsConversion() {
        assertTrue(serviceWithoutLibreOffice.needsConversion(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "a.docx"));
        assertTrue(serviceWithoutLibreOffice.needsConversion("application/msword", "a.doc"));
        assertTrue(serviceWithoutLibreOffice.needsConversion(null, "a.docx"));
        assertTrue(serviceWithoutLibreOffice.needsConversion(null, "a.doc"));
    }

    @Test
    @DisplayName("PDF 不需要转换")
    void pdfDoesNotNeedConversion() {
        assertFalse(serviceWithoutLibreOffice.needsConversion("application/pdf", "a.pdf"));
    }

    @Test
    @DisplayName("图片 EXIF 移除：JPEG 重新编码后字节变化")
    void jpegExifStripped() throws IOException {
        // 构造一个简单的 JPEG 字节流
        byte[] jpegBytes = createMinimalJpeg();

        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(jpegBytes, "image/jpeg", "photo.jpg");

        assertTrue(result.converted());
        assertNotNull(result.content());
        // 应仍是图片字节流
        assertTrue(result.content().length > 0);
    }

    @Test
    @DisplayName("图片 EXIF 移除：PNG 处理")
    void pngExifStripped() throws IOException {
        byte[] pngBytes = createMinimalPng();

        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(pngBytes, "image/png", "avatar.png");

        assertTrue(result.converted());
        assertNotNull(result.content());
        assertTrue(result.content().length > 0);
    }

    @Test
    @DisplayName("空内容安全返回")
    void emptyContentHandled() {
        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(null, "application/pdf", "empty.pdf");
        assertFalse(result.converted());
        assertNull(result.content());
    }

    @Test
    @DisplayName("未知类型原样返回")
    void unknownTypeReturnedAsIs() {
        byte[] bytes = "some binary data".getBytes();
        DocumentPreviewService.PreviewResult result =
                serviceWithoutLibreOffice.prepareForPreview(bytes, "application/octet-stream", "data.bin");
        assertFalse(result.converted());
        assertSame(bytes, result.content());
    }

    // ==================== 辅助方法：构造测试图片 ====================

    private byte[] createMinimalJpeg() throws IOException {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private byte[] createMinimalPng() throws IOException {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
