import java.io.File;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.jar.JarFile;

/**
 * Puts a Dawn version's libraries on the game's class path, as Dawn's launcher does: Verity only installs mods, so the
 * Forge and NeoForge targets get Dawn's libraries this way. Attached with {@code -javaagent} (verity.json), it reads
 * {@code <its folder>/<verity.target>/classpath.txt}, one jar per line relative to its folder, written by
 * {@code .github/scripts/dawn_targets.py fetch}. A target without that file (Fabric, where Dawn Loader standalone
 * fetches Dawn itself) is left alone.
 * <br>
 * The jars go to the system class loader, which LaunchWrapper copies at start (Forge 1.8.9, 1.12.2), and to
 * {@code java.class.path} (and {@code legacyClassPath} when set), which NeoForge's launchers read.
 */
public final class ClasspathAgent {
    private ClasspathAgent() {}

    public static void premain(String args, Instrumentation inst) throws Exception {
        String target = System.getProperty("verity.target");
        if (target == null) return;
        Path folder = Paths.get(ClasspathAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        Path list = folder.resolve(target).resolve("classpath.txt");
        if (!Files.isRegularFile(list)) {
            System.err.println("[dawn-classpath] " + target + ": no " + list + ", nothing to add");
            return;
        }
        StringBuilder added = new StringBuilder();
        int count = 0;
        for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            Path jar = folder.resolve(line).toAbsolutePath();
            if (!Files.isRegularFile(jar)) throw new IllegalStateException("missing " + jar + ", listed in " + list);
            inst.appendToSystemClassLoaderSearch(new JarFile(jar.toFile()));
            added.append(File.pathSeparator).append(jar);
            count++;
        }
        System.setProperty("java.class.path", System.getProperty("java.class.path", "") + added);
        String legacy = System.getProperty("legacyClassPath");
        if (legacy != null) System.setProperty("legacyClassPath", legacy + added);
        System.err.println("[dawn-classpath] " + target + ": added " + count + " jar(s)");
    }
}
