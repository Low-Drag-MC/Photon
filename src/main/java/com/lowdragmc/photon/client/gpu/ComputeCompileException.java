package com.lowdragmc.photon.client.gpu;

import java.util.regex.Pattern;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;

/** A kernel the driver rejected. */
@Getter
public class ComputeCompileException extends Exception {
    /** NVIDIA's {@code 0(12) : error C1503: text}, Mesa's {@code 0:12(3): error: text}, and {@code ERROR: 0:12: text}. */
    private static final Pattern COMPLAINT = Pattern.compile(
            "(?m)^(?:\\d+\\((\\d+)\\) : error \\w+: |\\d+:(\\d+)\\(\\d+\\): error: |ERROR: \\d+:(\\d+): )(.*)$");

    /** @param line in the {@link #getSource}, from 1 */
    public record Complaint(int line, String text) {
    }

    private final String label;
    private final String source;
    /** The first thing the driver names a line for; null when it says it in a way of its own. */
    @Nullable
    private final Complaint complaint;

    public ComputeCompileException(String label, String log, String source) {
        super("Kernel " + label + " does not compile:\n" + log.strip());
        this.label = label;
        this.source = source;
        this.complaint = complaint(log);
    }

    /** For what is wrong with it before the driver gets to see it. */
    public ComputeCompileException(String label, Complaint complaint, String source) {
        super("Kernel " + label + " does not compile:\n" + complaint.line + ": " + complaint.text);
        this.label = label;
        this.source = source;
        this.complaint = complaint;
    }

    @Nullable
    static Complaint complaint(String log) {
        var found = COMPLAINT.matcher(log);
        if (!found.find()) return null;
        for (int group = 1; group <= 3; group++) {
            if (found.group(group) != null) return new Complaint(Integer.parseInt(found.group(group)), found.group(4).strip());
        }
        return null;
    }
}
