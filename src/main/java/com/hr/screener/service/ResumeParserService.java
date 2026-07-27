package com.hr.screener.service;

import org.apache.tika.Tika;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

@Service
public class ResumeParserService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParserService.class);
    private final Tika tika = new Tika();

    /**
     * 解析简历文件，提取纯文本
     */
    public String parse(File file) throws Exception {
        String mimeType = tika.detect(file);
        log.info("检测到文件类型: {} - {}", mimeType, file.getName());

        BodyContentHandler handler = new BodyContentHandler(-1);
        Metadata metadata = new Metadata();
        ParseContext context = new ParseContext();
        AutoDetectParser parser = new AutoDetectParser();

        try (InputStream input = new FileInputStream(file)) {
            parser.parse(input, handler, metadata, context);
        }

        String text = handler.toString().trim();
        if (text.isEmpty()) {
            log.warn("文件解析结果为空: {}", file.getName());
            return "[解析失败：文件内容为空或为扫描件，请人工处理]";
        }

        log.info("成功提取 {} 字符 - {}", text.length(), file.getName());
        return text;
    }
}
