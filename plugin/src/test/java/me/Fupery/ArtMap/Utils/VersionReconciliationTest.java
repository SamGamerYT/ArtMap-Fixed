package me.Fupery.ArtMap.Utils;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import me.Fupery.ArtMap.api.Utils.Version;
import me.Fupery.ArtMap.api.Utils.VersionHandler;

class VersionReconciliationTest {
    @ParameterizedTest
    @CsvSource({"1.21.11,1.21.11", "1.21.11-R0.1-SNAPSHOT,1.21.11", "26.1.2.build.72-stable,26.1.2",
        "26.2.build.2633-stable,26.2.0", "26.3.build.181-stable,26.3.0", "git-Purpur-2633 (MC: 1.21.11),1.21.11",
        "26.2.build.2633-stable (Minecraft version: 1.21.11),1.21.11", "garbage,0", "999999999999999999.1,0"})
    void numericMetadataAndLabeledMinecraft(String input,String expected) { assertEquals(expected,Version.getBukkitVersion(input).toString()); }
    @Test void missingInputsAndComparisonPrecision() {
        assertEquals("0",Version.getBukkitVersion(null).toString());
        assertEquals("0",Version.getBukkitVersion("").toString());
        assertTrue(Version.getBukkitVersion("1.20").isLessThan(1,20,2));
        assertTrue(new Version(7,0,4).isEqualTo(7),"upstream plugin range precision is retained");
        assertEquals(VersionHandler.BukkitVersion.v26_3,VersionHandler.checkVersion(Version.getBukkitVersion("26.3.build.181-stable")));
    }
}
