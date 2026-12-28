package org.openl.rules.webstudio.dependencies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.eclipse.aether.artifact.DefaultArtifact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShippedLibrariesTest {

    @TempDir
    Path temp;

    @Test
    void containsAJarWithTheMavenDescriptorWhateverTheVersion() {
        assertTrue(contains("org.apache.commons:commons-lang3:0.0.1"));
    }

    @Test
    void containsAJarWithoutTheMavenDescriptorByItsName() {
        assertTrue(contains("org.springframework:spring-beans:0.0.1"));
        assertFalse(contains("com.acme:spring-beans:0.0.1"), "a jar with the same name, but of a different group");
    }

    @Test
    void leavesOutWhatOnlyOpenLRuleServicesShip() {
        assertFalse(contains("org.openl.rules:org.openl.rules.ruleservice.ws.storelogdata:7.2.0"));
        assertFalse(contains("com.example:absent:1.0.0"));
    }

    /** A jar with the name of the artifact is the library only if it holds classes of the group. */
    @Test
    void tellsAJarByTheClassesOfTheGroup() throws IOException {
        var utils = jar("utils-2.57.9.jar", "software/amazon/awssdk/utils/Validate.class");
        var beans = jar("spring-beans-6.2.0.jar", "org/springframework/beans/BeanUtils.class");

        assertTrue(ShippedLibraries.holdsClassesOf(utils, "software.amazon.awssdk"));
        assertFalse(ShippedLibraries.holdsClassesOf(utils, "com.acme"));
        assertTrue(ShippedLibraries.holdsClassesOf(beans, "org.springframework"));
        assertTrue(ShippedLibraries.holdsClassesOf(beans, "org.springframework.boot"),
                "the classes of the group can be in the package of the company");
        assertFalse(ShippedLibraries.holdsClassesOf(temp.resolve("absent.jar"), "com.acme"));
    }

    /** The name of the artifact is the part of the name of the jar before the version. */
    @Test
    void namesTheArtifactAJarIsNamedAfter() {
        assertEquals("spring-beans", ShippedLibraries.artifactOf("spring-beans-6.2.0.jar"));
        assertEquals("utils", ShippedLibraries.artifactOf("utils-2.57.9-SNAPSHOT.jar"));
        assertEquals("a", ShippedLibraries.artifactOf("a-1.jar"));
        assertEquals("-", ShippedLibraries.artifactOf("--1.jar"), "the name of the artifact can be a dash");
        assertNull(ShippedLibraries.artifactOf("-1.jar"), "the name of the artifact is empty");
        assertNull(ShippedLibraries.artifactOf("spring-beans.jar"), "a jar without a version");
        assertNull(ShippedLibraries.artifactOf("spring-beans-6.2.0.zip"), "not a jar");
        assertNull(ShippedLibraries.artifactOf("a-.jar"));
    }

    private static boolean contains(String coordinates) {
        return ShippedLibraries.contains(new DefaultArtifact(coordinates));
    }

    private Path jar(String name, String entry) throws IOException {
        var file = temp.resolve(name);
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.closeEntry();
        }
        return file;
    }
}
