package com.hr.screener.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.IIOImage;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * 文档预览服务 — 实现文档第 8 节"PDF 直接预览，Word 服务端转 PDF；图片移除 EXIF"。
 *
 * <p>能力：
 * <ul>
 *   <li>PDF：直接返回原字节流（浏览器内嵌预览）</li>
 *   <li>Word（.doc/.docx）：调用 LibreOffice 服务端转换为 PDF</li>
 *   <li>图片（JPEG/PNG）：移除 EXIF 元数据后返回</li>
 * </ul>
 *
 * <p>Word 转 PDF 实现策略：
 * <ul>
 *   <li>使用 LibreOffice 命令行（soffice --headless --convert-to pdf）</li>
 *   <li>生产环境必须安装 LibreOffice 并配置 app.security.libreoffice-path</li>
 *   <li>转换在临时目录中进行，转换完成后立即清理</li>
 *   <li>未配置或调用失败时返回原文件并记录警告</li>
 * </ul>
 *
 * <p>安全约束：
 * <ul>
 *   <li>所有转换在临时目录完成，转换后立即删除</li>
 *   <li>文件名经过校验，防止路径穿越</li>
 *   <li>调用方负责附件下载令牌校验，本服务只关注内容转换</li>
 * </ul>
 */
@Service
public class DocumentPreviewService {

    private static final Logger log = LoggerFactory.getLogger(DocumentPreviewService.class);

    public static final String TYPE_PDF = "application/pdf";
    public static final String TYPE_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    public static final String TYPE_DOC = "application/msword";

    private static final Set<String> IMAGE_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png"
    );

    /** LibreOffice 可执行文件路径（如 /usr/bin/soffice 或 C:\Program Files\LibreOffice\program\soffice.exe） */
    private final String libreofficePath;

    /** LibreOffice 转换超时（秒） */
    private final int convertTimeoutSeconds;

    public DocumentPreviewService(
            @Value("${app.security.libreoffice-path:}") String libreofficePath,
            @Value("${app.security.libreoffice-timeout-seconds:60}") int convertTimeoutSeconds) {
        this.libreofficePath = libreofficePath != null ? libreofficePath.trim() : "";
        this.convertTimeoutSeconds = convertTimeoutSeconds;
        if (this.libreofficePath.isEmpty()) {
            log.warn("LibreOffice 路径未配置（app.security.libreoffice-path），Word 转 PDF 功能将降级为返回原文件");
        } else {
            log.info("DocumentPreviewService 初始化: libreoffice={}, timeout={}s",
                    this.libreofficePath, this.convertTimeoutSeconds);
        }
    }

    /**
     * 预览结果。
     */
    public record PreviewResult(byte[] content, String contentType, String originalFilename, boolean converted) {
    }

    /**
     * 处理附件用于预览：
     * - PDF：原样返回
     * - Word：转 PDF
     * - 图片：移除 EXIF
     * - 其他：原样返回
     */
    public PreviewResult prepareForPreview(byte[] content, String contentType, String originalFilename) {
        if (content == null || content.length == 0) {
            return new PreviewResult(content, contentType, originalFilename, false);
        }

        String mime = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";
        String filename = originalFilename != null ? originalFilename.toLowerCase(Locale.ROOT) : "";

        try {
            // 1. PDF：直接返回
            if (mime.contains("pdf") || filename.endsWith(".pdf")) {
                return new PreviewResult(content, TYPE_PDF, originalFilename, false);
            }

            // 2. Word：转 PDF
            if (mime.contains("wordprocessing") || filename.endsWith(".docx")
                    || mime.equals(TYPE_DOC) || filename.endsWith(".doc")) {
                byte[] pdf = convertWordToPdf(content, filename);
                if (pdf != null) {
                    String previewName = replaceExtension(originalFilename, ".pdf");
                    return new PreviewResult(pdf, TYPE_PDF, previewName, true);
                }
                // 转换失败，返回原文件
                return new PreviewResult(content, contentType, originalFilename, false);
            }

            // 3. 图片：移除 EXIF
            if (IMAGE_TYPES.stream().anyMatch(mime::contains) || isImageExt(filename)) {
                byte[] stripped = stripExif(content, mime);
                return new PreviewResult(stripped, contentType, originalFilename, true);
            }
        } catch (Exception e) {
            log.warn("文档预览处理失败，返回原文件: name={}, type={}, err={}",
                    originalFilename, contentType, e.getMessage());
        }

        return new PreviewResult(content, contentType, originalFilename, false);
    }

    /**
     * 仅检查文件是否需要转换。
     */
    public boolean needsConversion(String contentType, String filename) {
        String mime = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";
        String name = filename != null ? filename.toLowerCase(Locale.ROOT) : "";
        return mime.contains("wordprocessing") || name.endsWith(".docx")
                || mime.equals(TYPE_DOC) || name.endsWith(".doc")
                || IMAGE_TYPES.stream().anyMatch(mime::contains)
                || isImageExt(name);
    }

    // ==================== Word → PDF (LibreOffice) ====================

    /**
     * 使用 LibreOffice 将 Word 文档转换为 PDF。
     *
     * @param wordBytes Word 文档字节流
     * @param filename  原始文件名（用于推断扩展名）
     * @return PDF 字节流，转换失败返回 null
     */
    private byte[] convertWordToPdf(byte[] wordBytes, String filename) throws IOException {
        if (libreofficePath.isEmpty()) {
            log.warn("LibreOffice 未配置，跳过 Word→PDF 转换: name={}", filename);
            return null;
        }

        String ext = filename.endsWith(".doc") ? ".doc" : ".docx";
        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory("word-to-pdf-");
            String safeName = "input" + ext;
            Path inputFile = tempDir.resolve(safeName);

            // 写入原始 Word 文件
            Files.write(inputFile, wordBytes);

            // 调用 LibreOffice 转换
            ProcessBuilder pb = new ProcessBuilder(
                    libreofficePath,
                    "--headless",
                    "--nologo",
                    "--nofirststartwizard",
                    "--convert-to", "pdf",
                    "--outdir", tempDir.toString(),
                    inputFile.toString()
            );
            pb.redirectErrorStream(true);
            Process process = pb.start();

            boolean finished = process.waitFor(
                    convertTimeoutSeconds * 1000L, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("LibreOffice 转换超时: name={}, timeout={}s", filename, convertTimeoutSeconds);
                return null;
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                String errorOutput = new String(process.getInputStream().readAllBytes());
                log.warn("LibreOffice 转换失败: name={}, exitCode={}, output={}",
                        filename, exitCode, errorOutput);
                return null;
            }

            // 读取生成的 PDF
            Path pdfFile = tempDir.resolve("input.pdf");
            if (!Files.exists(pdfFile)) {
                log.warn("LibreOffice 转换后未找到 PDF 文件: name={}", filename);
                return null;
            }

            byte[] pdfBytes = Files.readAllBytes(pdfFile);
            log.debug("Word→PDF 转换成功: name={}, in={}B, out={}B", filename, wordBytes.length, pdfBytes.length);
            return pdfBytes;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("LibreOffice 转换被中断: name={}", filename);
            return null;
        } catch (Exception e) {
            log.warn("Word→PDF 转换异常: name={}, err={}", filename, e.getMessage());
            return null;
        } finally {
            // 清理临时文件
            if (tempDir != null) {
                cleanupTempDir(tempDir);
            }
        }
    }

    /**
     * 安全清理临时目录。
     */
    private void cleanupTempDir(Path tempDir) {
        try (var paths = Files.list(tempDir)) {
            paths.forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { }
            });
            Files.deleteIfExists(tempDir);
        } catch (IOException e) {
            log.warn("清理临时目录失败: {}", tempDir);
        }
    }

    // ==================== 图片 EXIF 移除 ====================

    /**
     * 移除图片 EXIF 元数据（含 GPS、设备、时间等隐私信息）。
     *
     * <p>实现策略：读取图像像素，重新写入为无元数据的图像。
     */
    private byte[] stripExif(byte[] imageBytes, String contentType) throws IOException {
        String format = contentType != null && contentType.contains("png") ? "png" : "jpg";

        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(imageBytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                log.debug("无可用 ImageReader，跳过 EXIF 移除: type={}", contentType);
                return imageBytes;
            }

            ImageReader reader = readers.next();
            reader.setInput(iis);
            ImageReadParam param = reader.getDefaultReadParam();
            BufferedImage image = reader.read(0, param);
            reader.dispose();

            // 重新写入为无 EXIF 的图像
            ByteArrayOutputStream out = new ByteArrayOutputStream(imageBytes.length);
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(format);
            if (!writers.hasNext()) {
                log.debug("无可用 ImageWriter，跳过 EXIF 移除: type={}", contentType);
                return imageBytes;
            }

            ImageWriter writer = writers.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(ios);
                // 显式构造空 metadata，避免继承原 EXIF
                var emptyMeta = writer.getDefaultImageMetadata(
                        new ImageTypeSpecifier(image), null);
                writer.write(null, new IIOImage(image, null, emptyMeta), null);
            }
            writer.dispose();

            byte[] stripped = out.toByteArray();
            log.debug("EXIF 移除: in={}B, out={}B, format={}", imageBytes.length, stripped.length, format);
            return stripped;
        }
    }

    private static boolean isImageExt(String filename) {
        return filename.endsWith(".jpg") || filename.endsWith(".jpeg") || filename.endsWith(".png");
    }

    private static String replaceExtension(String filename, String newExt) {
        if (filename == null) return "preview" + newExt;
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) + newExt : filename + newExt;
    }
}
