package org.openl.rules.common.impl;

import java.math.BigInteger;
import java.util.regex.Pattern;

import lombok.Getter;

import org.openl.rules.common.CommonVersion;

public class CommonVersionImpl implements CommonVersion {
    private static final Pattern ONLY_DIGITS = Pattern.compile("\\d+");
    private static final String VERSION_PATTERN = "\\d+\\.\\d+(\\.\\d++.*)?";
    @Getter
    private int major = MAX_MM_INT;
    @Getter
    private int minor = MAX_MM_INT;
    @Getter
    private String revision = "0";

    private String versionName;

    public CommonVersionImpl(int revision) {
        this.revision = String.valueOf(revision);
    }

    /**
     * x -> revision x.y -> major.minor x.y.z -> major.minor.revision
     */
    public CommonVersionImpl(String s) {
        if (!s.matches(VERSION_PATTERN)) {
            revision = s;
            return;
        }
        var version = s.split("\\.", -1);

        if (version.length == 1) {
            revision = version[0];
        } else {
            major = Integer.parseInt(version[0]);
            minor = Integer.parseInt(version[1]);
            if (version.length > 2) {
                revision = version[2];
            }
        }
    }

    @Override
    public int compareTo(CommonVersion o) {
        /* Version with the same Revisions always equal */
        if (revision.equals(o.getRevision())) {
            return 0;
        }

        /* Revision with num 0 always should be at last place */
        if ("0".equals(revision)) {
            return -1;
        } else if ("0".equals(o.getRevision())) {
            return 1;
        }

        if (major != o.getMajor()) {
            return major < o.getMajor() ? -1 : 1;
        }

        if (minor != o.getMinor()) {
            return minor < o.getMinor() ? -1 : 1;
        }

        return compareRevision(o);
    }

    private int compareRevision(CommonVersion other) {
        var otherRevision = other.getRevision();

        if (ONLY_DIGITS.matcher(revision).matches() && ONLY_DIGITS.matcher(otherRevision).matches()) {
            // A revision may be longer than an int holds: a Git commit id made of digits only is one
            return new BigInteger(revision).compareTo(new BigInteger(otherRevision));
        }

        // Not numbers. Compare as Strings.
        return revision.compareTo(otherRevision);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof CommonVersion commonVersion && compareTo(commonVersion) == 0;
    }

    @Override
    public String getVersionName() {
        if (versionName == null) {
            if (major != MAX_MM_INT && minor != MAX_MM_INT && major != -1 && minor != -1) {
                versionName = major + "." + minor + "." + revision;
            } else {
                versionName = revision;
            }
        }

        return versionName;
    }

    /** Versions of one revision are equal whatever their major and minor numbers, so only the revision is hashed. */
    @Override
    public int hashCode() {
        return revision.hashCode();
    }

    @Override
    public String toString() {
        return "versionName = " + getVersionName();
    }
}
