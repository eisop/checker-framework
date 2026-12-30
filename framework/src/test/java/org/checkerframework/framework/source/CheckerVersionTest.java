package org.checkerframework.framework.source;

import org.junit.Assert;
import org.junit.Test;

import java.util.Properties;

/** Unit tests for {@link SourceChecker#checkerVersion}. */
public class CheckerVersionTest {

    /**
     * Returns properties with the keys that checker/build.gradle selects.
     *
     * @param version the version that was built
     * @param dirty whether the build had uncommitted changes
     * @return the properties
     */
    private static Properties properties(String version, boolean dirty) {
        Properties result = new Properties();
        result.setProperty("git.build.version", version);
        result.setProperty("git.commit.id", "481decb9af735ea12450155acbeecbbaa31f755c");
        result.setProperty("git.commit.id.abbrev", "481decb");
        result.setProperty("git.commit.time", "2026-12-29T13:33:56-0500");
        result.setProperty("git.dirty", String.valueOf(dirty));
        return result;
    }

    /** The version of a release is only its number. */
    @Test
    public void release() {
        Assert.assertEquals(
                "3.55.1-eisop2", SourceChecker.checkerVersion(properties("3.55.1-eisop2", false)));
    }

    /** A modified release is not the release. */
    @Test
    public void modifiedRelease() {
        Assert.assertEquals(
                "3.55.1-eisop2, 2026-12-29, commit 481decb, dirty=true",
                SourceChecker.checkerVersion(properties("3.55.1-eisop2", true)));
    }

    /** The version of a snapshot names the commit. */
    @Test
    public void snapshot() {
        Assert.assertEquals(
                "3.55.1-eisop3-SNAPSHOT, 2026-12-29, commit 481decb",
                SourceChecker.checkerVersion(properties("3.55.1-eisop3-SNAPSHOT", false)));
    }

    /** The version of a snapshot shows uncommitted changes. */
    @Test
    public void modifiedSnapshot() {
        Assert.assertEquals(
                "3.55.1-eisop3-SNAPSHOT, 2026-12-29, commit 481decb, dirty=true",
                SourceChecker.checkerVersion(properties("3.55.1-eisop3-SNAPSHOT", true)));
    }

    /** The version of a snapshot names the branch, if one was checked out. */
    @Test
    public void snapshotOfBranch() {
        Properties properties = properties("3.55.1-eisop3-SNAPSHOT", false);
        properties.setProperty("git.branch", "my-branch");
        Assert.assertEquals(
                "3.55.1-eisop3-SNAPSHOT, branch my-branch, 2026-12-29, commit 481decb",
                SourceChecker.checkerVersion(properties));
        for (String noBranch : new String[] {"HEAD", ""}) {
            properties.setProperty("git.branch", noBranch);
            Assert.assertEquals(
                    "3.55.1-eisop3-SNAPSHOT, 2026-12-29, commit 481decb",
                    SourceChecker.checkerVersion(properties));
        }
    }

    /** Missing information about the commit does not hide the version. */
    @Test
    public void onlyVersion() {
        for (String version : new String[] {"3.55.1-eisop2", "3.55.1-eisop3-SNAPSHOT"}) {
            Properties properties = new Properties();
            properties.setProperty("git.build.version", version);
            Assert.assertEquals(version, SourceChecker.checkerVersion(properties));
        }
    }

    /** Without a version, the result is null. */
    @Test
    public void noVersion() {
        Assert.assertNull(SourceChecker.checkerVersion(new Properties()));
    }
}
