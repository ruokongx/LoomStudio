package dev.loomstudio.core.parser;

/** 解析失败时抛出，携带明确的错误信息（不静默错读）。 */
public class ParseException extends RuntimeException {

    public ParseException(String message) {
        super(message);
    }

    public ParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
