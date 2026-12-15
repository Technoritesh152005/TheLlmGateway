package com.llmgateway.provider.compatible;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UpStreamErrorMessage {

    //it matches with message text
    private static final Pattern MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"");
    private static final int MAX_BODY_CHARS = 8_000;
    private static final int MAX_MESSAGE_CHARS = 300;

    //it extracts message from the error body
    static String extract(String body){
        if(body == null || body.isBlank()){
            return "";
        }
        String head = body.length()>MAX_BODY_CHARS ? body.substring(0,MAX_BODY_CHARS) : body;
        Matcher matcher = MESSAGE.matcher(head);
        if(!matcher.find()){
            return "";
        }
        String text = unescape(matcher.group(1)).strip();
        return text.length() > MAX_MESSAGE_CHARS ? text.substring(0, MAX_MESSAGE_CHARS) + "..." : text;

        /** Turns JSON escapes (\n, \", \\, \u00e9 ...) back into normal characters. */
        private static String unescape(String raw) {
            StringBuilder out = new StringBuilder(raw.length());
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (c != '\\' || i + 1 >= raw.length()) {
                    out.append(c);
                    continue;
                }
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case 'r' -> out.append('\r');
                    case 'u' -> {
                        if (i + 4 < raw.length()) {
                            try {
                                out.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                out.append('?');
                            }
                        } else {
                            out.append('?');
                        }
                    }
                    default -> out.append(next); // \" \\ \/ become the plain character
                }
            }
            return out.toString();
        }
    }

}
