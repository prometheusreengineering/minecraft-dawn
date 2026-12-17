package ing.prometheusreengineer.minecraft.dawn;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The in-game file checks hold here too, so a failure in game is the game's, not theirs. */
class FileChecksTest {
    @TempDir
    Path dir;

    @Test
    void configVariants() throws IOException {
        FileChecks.config(dir);
    }

    @Test
    void launcherLinkKeptAndPropertyRestored() throws IOException {
        System.clearProperty(PrometheusDawn.LAUNCHER_IPC);
        FileChecks.launcherLinkKept(dir);
        assertNull(System.getProperty(PrometheusDawn.LAUNCHER_IPC));
    }

    @Test
    void noOldFolderMovedHere() {
        // the working directory has no prometheus/dawn.migrated: only verity.json's games do
        assertThrows(AssertionError.class, FileChecks::oldFolderMoved);
    }
}
