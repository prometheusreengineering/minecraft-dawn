import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Installs a Dawn version's libraries and natives in the game, as Dawn's launcher does: Verity only installs mods, so
 * the Forge and NeoForge targets get the rest this way. Attached with {@code -javaagent} (verity.json), it reads
 * {@code <its folder>/<minecraft>-<loader>/classpath.txt}, written by {@code .github/scripts/dawn_targets.py fetch}:
 * one jar per line, relative to its folder, and {@code native <jar>} for a jar of native libraries. A target without
 * that file (Fabric, where Dawn Loader standalone fetches Dawn itself) is left alone.
 * <br>
 * The jars go to the system class loader, which LaunchWrapper copies at start (Forge 1.8.9, 1.12.2), and to
 * {@code java.class.path} (and {@code legacyClassPath} when set), which NeoForge's launchers read. Native jars are
 * extracted into the first folder of {@code java.library.path} (the instance's natives folder, where Dawn looks for
 * its browser), as launchers extract them.
 */
public final class ClasspathAgent {
    private static final String NATIVE = "native ";

    private ClasspathAgent() {}

    public static void premain(String args, Instrumentation inst) throws Exception {
        String target = System.getProperty("verity.target");
        if (target == null) return;
        Path folder = Paths.get(ClasspathAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        Path list = folder.resolve(dawnTarget(target)).resolve("classpath.txt");
        if (!Files.isRegularFile(list)) {
            System.err.println("[dawn-classpath] " + target + ": no " + list + ", nothing to add");
            return;
        }
        Path natives = nativesFolder();
        StringBuilder added = new StringBuilder();
        int jars = 0, extracted = 0;
        for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith(NATIVE)) {
                if (natives == null) throw new IllegalStateException("no java.library.path to extract " + line + " into");
                extracted += extract(existing(folder, line.substring(NATIVE.length()).trim(), list), natives);
                continue;
            }
            Path jar = existing(folder, line, list);
            inst.appendToSystemClassLoaderSearch(new JarFile(jar.toFile()));
            added.append(File.pathSeparator).append(jar);
            jars++;
        }
        System.setProperty("java.class.path", System.getProperty("java.class.path", "") + added);
        String legacy = System.getProperty("legacyClassPath");
        if (legacy != null) System.setProperty("legacyClassPath", legacy + added);
        System.err.println("[dawn-classpath] " + target + ": added " + jars + " jar(s), extracted " + extracted
                + " native file(s)" + (natives == null ? "" : " into " + natives));
    }

    /** {@code <minecraft>-<loader>}: Verity adds the loader's version to the ids of targets that pin one. */
    static String dawnTarget(String target) {
        for (String loader : new String[]{"-neoforge", "-forge", "-fabric"}) {
            int at = target.indexOf(loader);
            if (at > 0 && (at + loader.length() == target.length() || target.charAt(at + loader.length()) == '-')) {
                return target.substring(0, at + loader.length());
            }
        }
        return target;
    }

    private static Path existing(Path folder, String relative, Path list) {
        Path jar = folder.resolve(relative).toAbsolutePath();
        if (!Files.isRegularFile(jar)) throw new IllegalStateException("missing " + jar + ", listed in " + list);
        return jar;
    }

    private static Path nativesFolder() {
        String path = System.getProperty("java.library.path");
        if (path == null || path.isEmpty()) return null;
        return Paths.get(path.split(File.pathSeparator)[0]).toAbsolutePath();
    }

    /** The jar's files, without META-INF, into the folder; a file already there with the same size is kept. */
    private static int extract(Path jar, Path into) throws IOException {
        int count = 0;
        try (JarFile file = new JarFile(jar.toFile())) {
            for (Enumeration<JarEntry> entries = file.entries(); entries.hasMoreElements(); ) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || entry.getName().startsWith("META-INF/")) continue;
                Path out = into.resolve(entry.getName()).normalize();
                if (!out.startsWith(into)) throw new IllegalStateException(jar + ": " + entry.getName() + " leaves " + into);
                if (Files.isRegularFile(out) && Files.size(out) == entry.getSize()) continue;
                Files.createDirectories(out.getParent());
                try (InputStream in = file.getInputStream(entry)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
                count++;
            }
        }
        return count;
    }
}
