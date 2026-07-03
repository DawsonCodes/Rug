package com.dawsoncodes.rug.skin;

import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;

/** One resolved (or failed) skin lookup: texture value/signature plus source info. */
public final class SkinResult {

    public final String name;
    public final String source;
    public final String value;
    public final String signature;
    public final String error;

    private SkinResult(String name, String source, String value, String signature, String error) {
        this.name = Names.sanitize(name);
        this.source = source == null ? "unknown" : source;
        this.value = value;
        this.signature = signature;
        this.error = error;
    }

    public static SkinResult ok(String name, String source, String value, String signature) {
        return new SkinResult(name, source, value, signature, null);
    }

    public static SkinResult fail(String name, String source, String error) {
        return new SkinResult(name, source, null, null, error == null ? "unknown error" : error);
    }

    public boolean hasTexture() {
        return value != null && !value.isEmpty();
    }

    public String statusLine() {
        char c = Text.COLOR;
        if (hasTexture()) {
            return c + "aOK " + c + "7source=" + c + "e" + source + c + "7 valueChars=" + c + "e" + value.length()
                    + c + "7 signed=" + c + "e" + (signature != null && !signature.isEmpty());
        }
        return c + "cFAILED " + c + "7source=" + c + "e" + source + c + "7 error=" + c + "c" + Text.safeText(error);
    }
}
