package com.disaster.util;

/**
 * 用等宽字符在聊天栏里拼出矩形框：中文按 2 个单位、ASCII 按 1 个单位计算，
 * 颜色码不计入宽度。行内内容用空格补到同一宽度并居中。
 */
public final class ChatFrame {

    /** 框宽（单位）。聊天栏按默认宽度大约能放下 33 个 '='。 */
    public static final int WIDTH = 33;

    private ChatFrame() {
    }

    public static String border(String color) {
        return color + "=".repeat(WIDTH);
    }

    /** 带标题的分隔线：两侧 '=' 数量相同。 */
    public static String title(String legacyText) {
        int units = width(legacyText);
        int fill = Math.max(0, WIDTH - units - 2);
        int side = fill / 2;
        StringBuilder sb = new StringBuilder();
        sb.append("=".repeat(side)).append(' ').append(legacyText).append(' ')
                .append("=".repeat(side));
        int used = side * 2 + units + 2;
        if (used < WIDTH) {
            sb.append(" ".repeat(WIDTH - used));
        }
        return sb.toString();
    }

    /** 把一行内容用前置空格居中到框宽（尾部空格不可见，无需补）。 */
    public static String line(String legacyText) {
        int units = width(legacyText);
        int pad = Math.max(0, (WIDTH - units) / 2);
        return " ".repeat(pad) + legacyText;
    }

    /** 计算可见宽度：中文/全角算 2，其余算 1；& 与 § 颜色码跳过。 */
    public static int width(String text) {
        if (text == null) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '§' || ch == '&') {
                i++;
                continue;
            }
            total += isWide(ch) ? 2 : 1;
        }
        return total;
    }

    private static boolean isWide(char ch) {
        return (ch >= 0x2E80 && ch <= 0xA4CF)
                || (ch >= 0xAC00 && ch <= 0xD7A3)
                || (ch >= 0xF900 && ch <= 0xFAFF)
                || (ch >= 0xFF00 && ch <= 0xFF60)
                || (ch >= 0xFFE0 && ch <= 0xFFE6);
    }
}
