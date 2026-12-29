package tech.kayys.numou.bos.domain.identity;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable namespace of a verified suite publisher; it is not an authentication principal. */
public record PublisherId(String value) {
    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]+(?:[.-][a-z0-9]+)*");
    public PublisherId {
        Objects.requireNonNull(value, "value cannot be null");
        value = value.trim();
        if (!FORMAT.matcher(value).matches()) throw new IllegalArgumentException("publisher id must be a lowercase namespace");
    }
    public static PublisherId of(String value) { return new PublisherId(value); }
}
