package com.termux.app;

import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regression test for commit 1937595c: "Fixed: Revert desugar_jdk_libs back to 1.1.5"
 *
 * The desugar_jdk_libs dependency was bumped to 2.1.2 in PR #3619, but this caused build
 * errors for reverse dependencies (e.g. Termux:API) when using the local Maven repository
 * guide, producing errors like:
 *
 *   Dependency 'com.termux:termux-shared:0.118.0' requires desugar_jdk_libs version to be
 *   2.1.2 or above for :app, which is currently 1.1.5
 *
 * Additionally, version 2.1.2 adds java.nio.file APIs that are untested and known to be
 * broken, so they will be removed from Termux rather than being bumped.
 *
 * This test ensures that:
 * 1. desugar_jdk_libs remains at version 1.1.5 in both app and termux-shared modules.
 * 2. Both modules use the same version to prevent version mismatch build errors.
 *
 * @see <a href="https://github.com/termux/termux-app/pull/3619#discussion_r2680770189">PR #3619 discussion</a>
 */
public class DesugarJdkLibsRegressionTest {

    /** The required desugar_jdk_libs version after the revert in commit 1937595c. */
    private static final String EXPECTED_DESUGAR_VERSION = "1.1.5";

    /**
     * Pattern to match the coreLibraryDesugaring dependency declaration and capture the version.
     * Matches lines like: coreLibraryDesugaring "com.android.tools:desugar_jdk_libs:1.1.5"
     */
    private static final Pattern DESUGAR_VERSION_PATTERN = Pattern.compile(
        "coreLibraryDesugaring\\s+[\"']com\\.android\\.tools:desugar_jdk_libs:([^\"']+)[\"']"
    );

    /**
     * Extracts the desugar_jdk_libs version from a build.gradle file.
     *
     * @param buildGradlePath path to the build.gradle file
     * @return the version string, or null if not found
     */
    private String extractDesugarVersion(Path buildGradlePath) throws IOException {
        String content = new String(Files.readAllBytes(buildGradlePath));
        Matcher matcher = DESUGAR_VERSION_PATTERN.matcher(content);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    /**
     * Finds the project root directory by walking up from the current working directory
     * looking for the settings.gradle file.
     */
    private Path findProjectRoot() {
        // Try common locations relative to the working directory
        Path cwd = Paths.get(System.getProperty("user.dir"));

        // Walk up from cwd looking for settings.gradle
        Path candidate = cwd;
        while (candidate != null) {
            if (Files.exists(candidate.resolve("settings.gradle"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }

        // Fallback: if running from the app module, the root is one level up
        Assert.fail("Could not find project root directory (settings.gradle) starting from: " + cwd);
        return null; // unreachable
    }

    @Test
    public void testAppDesugarJdkLibsVersion() throws IOException {
        Path projectRoot = findProjectRoot();
        Path appBuildGradle = projectRoot.resolve("app").resolve("build.gradle");

        Assert.assertTrue("app/build.gradle must exist at: " + appBuildGradle,
            Files.exists(appBuildGradle));

        String version = extractDesugarVersion(appBuildGradle);
        Assert.assertNotNull("desugar_jdk_libs dependency not found in app/build.gradle", version);
        Assert.assertEquals(
            "app/build.gradle: desugar_jdk_libs must be " + EXPECTED_DESUGAR_VERSION
                + " to avoid build errors in reverse dependencies (see commit 1937595c). "
                + "Version 2.1.2+ adds untested java.nio.file APIs that are known to be broken.",
            EXPECTED_DESUGAR_VERSION, version);
    }

    @Test
    public void testTermuxSharedDesugarJdkLibsVersion() throws IOException {
        Path projectRoot = findProjectRoot();
        Path sharedBuildGradle = projectRoot.resolve("termux-shared").resolve("build.gradle");

        Assert.assertTrue("termux-shared/build.gradle must exist at: " + sharedBuildGradle,
            Files.exists(sharedBuildGradle));

        String version = extractDesugarVersion(sharedBuildGradle);
        Assert.assertNotNull("desugar_jdk_libs dependency not found in termux-shared/build.gradle", version);
        Assert.assertEquals(
            "termux-shared/build.gradle: desugar_jdk_libs must be " + EXPECTED_DESUGAR_VERSION
                + " to avoid build errors in reverse dependencies (see commit 1937595c). "
                + "Version 2.1.2+ adds untested java.nio.file APIs that are known to be broken.",
            EXPECTED_DESUGAR_VERSION, version);
    }

    @Test
    public void testDesugarJdkLibsVersionConsistencyAcrossModules() throws IOException {
        Path projectRoot = findProjectRoot();
        Path appBuildGradle = projectRoot.resolve("app").resolve("build.gradle");
        Path sharedBuildGradle = projectRoot.resolve("termux-shared").resolve("build.gradle");

        String appVersion = extractDesugarVersion(appBuildGradle);
        String sharedVersion = extractDesugarVersion(sharedBuildGradle);

        Assert.assertNotNull("desugar_jdk_libs dependency not found in app/build.gradle", appVersion);
        Assert.assertNotNull("desugar_jdk_libs dependency not found in termux-shared/build.gradle", sharedVersion);

        Assert.assertEquals(
            "desugar_jdk_libs version mismatch between app (" + appVersion
                + ") and termux-shared (" + sharedVersion + "). "
                + "Both modules must use the same version to prevent build errors like: "
                + "'Dependency com.termux:termux-shared:0.118.0 requires desugar_jdk_libs version to be X "
                + "or above for :app, which is currently Y' (see commit 1937595c).",
            appVersion, sharedVersion);
    }
}
