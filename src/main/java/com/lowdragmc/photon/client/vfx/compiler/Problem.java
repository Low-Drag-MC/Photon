package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Why a graph does not play, for its user to read.
 *
 * @param node the one to blame, null when that is not known
 */
public record Problem(Component text, @Nullable UUID node) {
    /** Where code written by the user goes: a function named after its node, with the first line of the code below. */
    public static final String CUSTOM_FUNCTION = "pv_custom_";
    private static final Pattern FUNCTION = Pattern.compile("^\\w+ (\\w+)\\(.*\\) *\\{?$");
    private static final Pattern CUSTOM = Pattern.compile("(?:" + CUSTOM_FUNCTION + "|kg_expr_)([0-9a-f_]+)");

    public static Problem of(StageError error) {
        return new Problem(Component.literal(error.message()), error.nodeUid());
    }

    /** What the driver said, in terms of the user's own code when it is about that. */
    public static Problem of(ComputeCompileException refused) {
        var complaint = refused.getComplaint();
        if (complaint == null) return new Problem(Component.literal(refused.getMessage()), null);
        var lines = refused.getSource().split("\n", -1);
        for (int i = Math.min(complaint.line(), lines.length) - 1; i >= 0; i--) {
            var function = FUNCTION.matcher(lines[i].stripTrailing());
            if (!function.matches()) continue;
            var custom = CUSTOM.matcher(function.group(1));
            var node = custom.matches() ? id(custom.group(1).replace("_", "")) : null;
            if (node != null) return new Problem(Component.translatable("vfx.error.code", complaint.line() - i - 1, complaint.text()), node);
            break;
        }
        return new Problem(Component.translatable("vfx.error.kernel", refused.getLabel(), complaint.line(), complaint.text()), null);
    }

    @Nullable
    private static UUID id(String digits) {
        if (digits.length() != 32) return null;
        return new UUID(Long.parseUnsignedLong(digits.substring(0, 16), 16), Long.parseUnsignedLong(digits.substring(16), 16));
    }

    @Override
    public String toString() {
        return text.getString();
    }
}
