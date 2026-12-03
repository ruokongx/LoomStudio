package dev.loomstudio.core.parser;

import java.util.regex.Pattern;

/** 格式嗅探：根据文本开头与结构判断属于哪种旗帜输入格式。 */
public final class FormatSniffer {

    /** banner code：b + 底色数字 + 若干 (短码 + 颜色数字)。 */
    private static final Pattern BANNER_CODE = Pattern.compile("^b\\d+([a-z]+\\d+)*$");

    /** LoomStudio 工程 JSON 的固定头部。 */
    private static final Pattern LOOMSTUDIO_JSON =
        Pattern.compile("(?s)\"format\"\\s*:\\s*\"loomstudio\"");

    private FormatSniffer() {
    }

    public static Format sniff(String text) {
        if (text == null) {
            return Format.UNKNOWN;
        }
        String t = text.trim();
        if (t.startsWith("\uFEFF")) {
            t = t.substring(1).trim();
        }
        if (t.isEmpty()) {
            return Format.UNKNOWN;
        }
        if (t.startsWith("/give") || t.startsWith("give ")) {
            return Format.GIVE_COMMAND;
        }
        if (t.startsWith("{")) {
            return LOOMSTUDIO_JSON.matcher(t).find() ? Format.LOOMSTUDIO_JSON : Format.LOOMBOOK_JSON;
        }
        if (t.startsWith("[")) {
            return Format.LOOMBOOK_JSON;
        }
        if (BANNER_CODE.matcher(t).matches()) {
            return Format.BANNER_CODE;
        }
        if (looksLikeBannerFile(t)) {
            return Format.BANNER_FILE;
        }
        return Format.UNKNOWN;
    }

    private static boolean looksLikeBannerFile(String t) {
        if (!t.contains(",")) {
            return false;
        }
        String[] fields = t.split(",", -1);
        if (fields.length < 3) {
            return false;
        }
        try {
            Integer.parseInt(fields[1].trim());
            Integer.parseInt(fields[2].trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
