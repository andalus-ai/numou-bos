package tech.kayys.numou.bos.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/** Semantic version identity for an immutable published suite definition. */
public record SuiteVersion(String value) implements Comparable<SuiteVersion> {
    private static final Pattern FORMAT = Pattern.compile("(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-([0-9A-Za-z.-]+))?(?:\\+([0-9A-Za-z.-]+))?");
    public SuiteVersion {
        Objects.requireNonNull(value, "value cannot be null");
        value = value.trim();
        if (!FORMAT.matcher(value).matches()) throw new IllegalArgumentException("suite version must follow semantic versioning");
    }
    public static SuiteVersion of(String value) { return new SuiteVersion(value); }
    @Override public int compareTo(SuiteVersion other) {
        var left = FORMAT.matcher(value);
        var right = FORMAT.matcher(other.value);
        left.matches(); right.matches();
        for (int i = 1; i <= 3; i++) {
            int comparison = Long.compare(Long.parseLong(left.group(i)), Long.parseLong(right.group(i)));
            if (comparison != 0) return comparison;
        }
        String leftPre = left.group(4);
        String rightPre = right.group(4);
        if (leftPre == null && rightPre == null) return 0;
        if (leftPre == null) return 1;
        if (rightPre == null) return -1;
        return leftPre.compareTo(rightPre);
    }
}
