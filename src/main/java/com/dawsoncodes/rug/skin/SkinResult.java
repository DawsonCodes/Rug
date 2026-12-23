package com.dawsoncodes.rug.skin;

import com.dawsoncodes.rug.util.Text;
import com.destroystokyo.paper.profile.ProfileProperty;

/** One resolved (or failed) skin lookup: texture value/signature plus source info. */
public final class SkinResult {

    public final String name;
    public final String source;
    public final String error;
    private final ProfileProperty property;

    private SkinResult(String name, String source, ProfileProperty property, String error) {
        this.name = name;
        this.source = source;
        this.property = property;
        this.error = error;
    }

    public static SkinResult ok(String name, String source, ProfileProperty property) {
        return new SkinResult(name, source, property, null);
    }

    public static SkinResult fail(String name, String source, String error) {
        return new SkinResult(name, source, null, error);
    }

    public boolean hasTexture() {
        return property != null;
    }

    public ProfileProperty property() {
        return property;
    }

    public String statusLine() {
        char c = Text.COLOR;
        return hasTexture()
                ? c + "afound " + c + "7(" + source + (property.isSigned() ? "" : ", unsigned") + ")"
                : c + "cnot found " + c + "7(" + source + ": " + error + ")";
    }
}
