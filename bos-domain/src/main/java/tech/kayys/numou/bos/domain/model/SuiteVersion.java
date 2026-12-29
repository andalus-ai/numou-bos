package tech.kayys.numou.bos.domain.model;

import java.math.BigInteger;
import java.util.Objects;
import java.util.regex.Pattern;

/** Semantic version identity for an immutable published suite definition. */
public record SuiteVersion(String value) {
    private static final Pattern FORMAT = Pattern.compile(
            "(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)"
                    + "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?"
                    + "(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?");

    public SuiteVersion {
        Objects.requireNonNull(value, "value cannot be null");
        value = value.trim();
        var matcher = FORMAT.matcher(value);
        if (!matcher.matches()) throw new IllegalArgumentException("suite version must follow semantic versioning");
        if (matcher.group(4) != null) {
            for (String identifier : matcher.group(4).split("\\.")) {
                if (identifier.matches("0\\d+")) {
                    throw new IllegalArgumentException("numeric prerelease identifiers cannot contain leading zeroes");
                }
            }
        }
    }

    public static SuiteVersion of(String value) { return new SuiteVersion(value); }

    /** Compares SemVer precedence; build metadata does not affect precedence. */
    public int comparePrecedence(SuiteVersion other) {
        Objects.requireNonNull(other, "other cannot be null");
        var left = FORMAT.matcher(value);
        var right = FORMAT.matcher(other.value);
        left.matches();
        right.matches();
        for (int i = 1; i <= 3; i++) {
            int comparison = new BigInteger(left.group(i)).compareTo(new BigInteger(right.group(i)));
            if (comparison != 0) return comparison;
        }
        String leftPre = left.group(4);
        String rightPre = right.group(4);
        if (leftPre == null && rightPre == null) return 0;
        if (leftPre == null) return 1;
        if (rightPre == null) return -1;

        String[] leftParts = leftPre.split("\\.");
        String[] rightParts = rightPre.split("\\.");
        int count = Math.min(leftParts.length, rightParts.length);
        for (int i = 0; i < count; i++) {
            String a = leftParts[i];
            String b = rightParts[i];
            boolean aNumeric = a.matches("\\d+");
            boolean bNumeric = b.matches("\\d+");
            int comparison;
            if (aNumeric && bNumeric) {
                comparison = new BigInteger(a).compareTo(new BigInteger(b));
            } else if (aNumeric != bNumeric) {
                comparison = aNumeric ? -1 : 1;
            } else {
                comparison = a.compareTo(b);
            }
            if (comparison != 0) return comparison;
        }
        return Integer.compare(leftParts.length, rightParts.length);
    }
}
