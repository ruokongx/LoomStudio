package dev.loomstudio.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 文本文件读取：优先严格 UTF-8，失败后回退 GB18030，并处理 UTF-8/UTF-16 BOM。
 *
 * <p>MBD 的 {@code .banner} 默认是 UTF-8；但用户从 Windows 记事本/其他工具保存时
 * 可能是 GBK/GB18030 或带 BOM 的 UTF-16。直接 {@code Files.readString(UTF_8)}
 * 会让中文变成替换字符（界面上常显示为 ?），这里做兼容读取。
 */
public final class TextFileReader {

    private TextFileReader() {
    }

    public static String read(Path file) throws IOException {
        return decode(Files.readAllBytes(file));
    }

    public static String decode(byte[] bytes) {
        String text;
        if (bytes.length >= 3
            && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        } else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            text = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        } else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            text = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        } else {
            text = tryDecode(bytes, StandardCharsets.UTF_8);
            if (text == null) {
                text = tryDecode(bytes, Charset.forName("GB18030"));
            }
            if (text == null) {
                // 最后仍按 UTF-8 替换错误字节，交给上层做名称兜底
                text = new String(bytes, StandardCharsets.UTF_8);
            }
        }
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        return text;
    }

    private static String tryDecode(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }
}
