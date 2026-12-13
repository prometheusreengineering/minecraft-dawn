package ing.prometheusreengineer.minecraft.dawn;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DawnFolderTest {
    @Test
    void filesResolveInTheFolderTheLoaderGives() {
        Path folder = TestFolder.dawn();
        assertEquals(folder, DawnFolder.get());
        assertEquals(folder.resolve("captures").resolve("x.json"), DawnFolder.resolve("captures", "x.json"));
    }
}
