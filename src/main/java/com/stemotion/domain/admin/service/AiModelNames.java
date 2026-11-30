package com.stemotion.domain.admin.service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Names the provider behind a recorded model id, so the admin screens show what was really called
 * (for example gpt-4.1 through OpenAI) instead of a configured default.
 */
public final class AiModelNames {

    private static final Pattern SNAPSHOT_DATE = Pattern.compile("-\\d{4}-\\d{2}-\\d{2}$");

    private AiModelNames() {}

    /** Provider label for a model id as stored in ai_requests.model. */
    public static String provider(String model) {
        if (model == null || model.isBlank()) return "Unknown";
        String m = model.toLowerCase(Locale.ROOT);
        if (m.startsWith("remote")) return "Unknown";
        if (m.startsWith("whisper")) return "Whisper (local)";
        if (m.startsWith("gpt-") || m.startsWith("chatgpt") || m.startsWith("o1") || m.startsWith("o3")
                || m.startsWith("o4") || m.startsWith("text-embedding")) return "OpenAI";
        if (m.startsWith("gemini")) return "Google Gemini";
        if (m.startsWith("claude")) return "Anthropic";
        return "Unknown";
    }

    /** Model id without its snapshot date: gpt-4o-mini-2024-07-18 becomes gpt-4o-mini. */
    public static String shortName(String model) {
        if (model == null) return "";
        return SNAPSHOT_DATE.matcher(model.trim()).replaceFirst("");
    }
}
