package com.thirtydegreesray.openhub.http.core;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/** What decides whether an answer kept on the phone may be used. Pure Java, tested. */
final class CacheRules {

    private CacheRules() {
    }

    /**
     * GitHub answers with "Vary: Authorization": OkHttp then uses a kept answer only for the
     * very same token. The token of a browser sign-in changes every 8 hours, and with it every
     * kept page was lost, also without a connection. Returns the header without that word, or
     * null when nothing is left.
     */
    @Nullable
    static String varyWithoutToken(@NonNull List<String> vary) {
        StringBuilder rest = new StringBuilder();
        for (String line : vary) {
            for (String part : line.split(",")) {
                String name = part.trim();
                if (name.isEmpty() || name.equalsIgnoreCase("Authorization")) continue;
                if (rest.length() > 0) rest.append(", ");
                rest.append(name);
            }
        }
        return rest.length() == 0 ? null : rest.toString();
    }

    /**
     * Whether a kept answer may outlive its token: only when the address names the account
     * (?uniqueLoginId=) that the token belongs to, so accounts never see each other's pages.
     */
    static boolean outlivesToken(@Nullable String addressLogin, @Nullable String tokenLogin) {
        return addressLogin != null && addressLogin.equalsIgnoreCase(tokenLogin);
    }

    /** 304: what is kept is still right. Its headers replace the kept ones, so they follow the same rules. */
    static boolean maybeKept(int code) {
        return (code >= 200 && code < 300) || code == 304;
    }
}
