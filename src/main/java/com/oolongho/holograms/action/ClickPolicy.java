package com.oolongho.holograms.action;

import com.oolongho.holograms.api.action.ClickType;
import java.util.Locale;

public record ClickPolicy(String scope, boolean fallback, boolean both, double reach) {
    public ClickPolicy {
        scope = scope.toUpperCase(Locale.ROOT);
        if (!Double.isFinite(reach) || reach < 0) reach = 6;
    }

    public String key(String name, int page, int line, ClickType click) {
        return switch (scope) {
            case "HOLOGRAM" -> name;
            case "PAGE" -> name + ":" + page;
            case "LINE" -> name + ":" + page + ":" + line;
            case "CLICK" -> name + ":" + page + ":" + line + ":" + click;
            default -> "*";
        };
    }

    public boolean executePage(boolean anyLineActions, boolean matchingLineActions) {
        return matchingLineActions ? both : !anyLineActions || fallback;
    }
}
