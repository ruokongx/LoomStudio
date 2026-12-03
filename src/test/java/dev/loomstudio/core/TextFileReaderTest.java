package dev.loomstudio.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TextFileReaderTest {

    private static final String TEXT = "北京大学,1,1,0:0:0:1:1";

    @TempDir
    Path temp;

    @Test
    void readsUtf8() throws Exception {
        Path file = temp.resolve("utf8.banner");
        Files.write(file, TEXT.getBytes(StandardCharsets.UTF_8));
        assertTrue(TextFileReader.read(file).startsWith("北京大学"));
    }

    @Test
    void readsGb18030() throws Exception {
        Path file = temp.resolve("gbk.banner");
        Files.write(file, TEXT.getBytes(Charset.forName("GB18030")));
        assertTrue(TextFileReader.read(file).startsWith("北京大学"));
    }

    @Test
    void readsUtf8Bom() throws Exception {
        Path file = temp.resolve("bom.banner");
        byte[] body = TEXT.getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[body.length + 3];
        bytes[0] = (byte) 0xEF;
        bytes[1] = (byte) 0xBB;
        bytes[2] = (byte) 0xBF;
        System.arraycopy(body, 0, bytes, 3, body.length);
        Files.write(file, bytes);
        assertTrue(TextFileReader.read(file).startsWith("北京大学"));
    }

    @Test
    void readsUtf16LeBom() throws Exception {
        Path file = temp.resolve("utf16.banner");
        byte[] body = TEXT.getBytes(StandardCharsets.UTF_16LE);
        byte[] bytes = new byte[body.length + 2];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xFE;
        System.arraycopy(body, 0, bytes, 2, body.length);
        Files.write(file, bytes);
        assertTrue(TextFileReader.read(file).startsWith("北京大学"));
    }
}
