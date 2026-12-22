package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import java.util.Locale;
import java.util.regex.Pattern;

public record Slug(String value) {

    private static final Pattern VALID = Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9-]{1,38}[a-zA-Z0-9]$");

    public Slug {
        if (value == null || !VALID.matcher(value).matches()) {
            throw new DomainException(DomainException.Reason.INVALID,
                    "Invalid short code",
                    "A short code is 3 to 40 characters of letters, digits and hyphens, "
                            + "starting and ending with a letter or digit.");
        }
    }

    public String normalised() {
        return value.toLowerCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return value;
    }
}
