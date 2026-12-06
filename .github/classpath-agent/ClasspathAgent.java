import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Installs a Dawn version's libraries, natives and agents in the game, as Dawn's launcher does: Verity only installs
 * mods, so the Forge and NeoForge targets get the rest this way. Attached with {@code -javaagent} (verity.json), it
 * reads {@code <its folder>/<minecraft>-<loader>/classpath.txt}, written by {@code .github/scripts/dawn_targets.py
 * fetch}, with paths relative to its folder. One line each:
 * <ul>
 *   <li>{@code <jar>}: a library, added to the class path;</li>
 *   <li>{@code replace <maven folder> <version> <jar>}: Dawn's version of a library (Forge, where Dawn's launcher uses
 *       newer ASM, Gson, ...), put in place of the game's when that's another version, or added when the game has
 *       none (JOML);</li>
 *   <li>{@code native <jar>}: native libraries, extracted into the first folder of {@code java.library.path} (the
 *       instance's natives folder, where Dawn looks for its browser), as launchers extract them;</li>
 *   <li>{@code agent <jar>}: a Java agent Dawn's launcher starts the game with, added to the class path and started.</li>
 * </ul>
 * A target without that file (Fabric, where Dawn Loader standalone fetches Dawn itself) is left alone.
 * <br>
 * Libraries go to the system class loader, which LaunchWrapper copies at start (Forge 1.8.9, 1.12.2), and to
 * {@code java.class.path} (and {@code legacyClassPath} when set), which NeoForge's launchers read.
 */
public final class ClasspathAgent {
    private static final String REPLACE = "replace ", NATIVE = "native ", AGENT = "agent ";

    private ClasspathAgent() {}

    public static void premain(String args, Instrumentation inst) throws Exception {
        String target = System.getProperty("verity.target");
        if (target == null) return;
        Path folder = Paths.get(ClasspathAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        Path list = folder.resolve(dawnTarget(target)).resolve("classpath.txt");
        if (!Files.isRegularFile(list)) {
            log(target + ": no " + list + ", nothing to add");
            return;
        }
        Path natives = nativesFolder();
        List<String[]> replacements = new ArrayList<>();
        List<Path> agents = new ArrayList<>();
        StringBuilder added = new StringBuilder();
        int jars = 0, extracted = 0;
        for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith(REPLACE)) {
                String[] parts = line.substring(REPLACE.length()).trim().split(" ", 3);
                replacements.add(new String[]{parts[0], parts[1], existing(folder, parts[2], list).toString()});
            } else if (line.startsWith(NATIVE)) {
                if (natives == null) throw new IllegalStateException("no java.library.path to extract " + line + " into");
                extracted += extract(existing(folder, line.substring(NATIVE.length()).trim(), list), natives);
            } else {
                boolean agent = line.startsWith(AGENT);
                Path jar = existing(folder, agent ? line.substring(AGENT.length()).trim() : line, list);
                inst.appendToSystemClassLoaderSearch(new JarFile(jar.toFile()));
                added.append(File.pathSeparator).append(jar);
                if (agent) agents.add(jar);
                else jars++;
            }
        }
        int replaced = replacements.isEmpty() ? 0 : replace(replacements);
        System.setProperty("java.class.path", System.getProperty("java.class.path", "") + added);
        String legacy = System.getProperty("legacyClassPath");
        if (legacy != null) System.setProperty("legacyClassPath", legacy + added);
        log(target + ": added " + jars + " jar(s), replaced " + replaced + ", extracted " + extracted + " native file(s)"
                + (natives == null ? "" : " into " + natives));
        for (Path jar : agents) {
            String main;
            try (JarFile file = new JarFile(jar.toFile())) {
                main = file.getManifest().getMainAttributes().getValue("Premain-Class");
            }
            if (main == null) throw new IllegalStateException(jar + " has no Premain-Class");
            Method premain = Class.forName(main, true, ClassLoader.getSystemClassLoader())
                    .getMethod("premain", String.class, Instrumentation.class);
            premain.invoke(null, null, inst);
            log(target + ": started agent " + main + " from " + jar.getFileName());
        }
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

    /**
     * Puts each replacement where the game's copy of that library is on the system class path. Only Java 8's
     * class loader (Forge's LaunchWrapper games) can be changed like this: it rebuilds its class path, which
     * LaunchWrapper copies when it starts, before anything from it is loaded.
     */
    private static int replace(List<String[]> replacements) throws ReflectiveOperationException, IOException {
        ClassLoader system = ClassLoader.getSystemClassLoader();
        if (!(system instanceof URLClassLoader)) {
            throw new IllegalStateException("can only replace libraries on Java 8, not " + System.getProperty("java.version"));
        }
        List<URL> urls = new ArrayList<>();
        int replaced = 0;
        // A library listed twice (1.12.2's log4j): the first one wins, as on the launcher's class path.
        Map<String, String[]> byFolder = new LinkedHashMap<>();
        for (String[] replacement : replacements) byFolder.putIfAbsent("/" + replacement[0] + "/", replacement);
        Set<String> found = new HashSet<>();
        for (URL url : ((URLClassLoader) system).getURLs()) {
            String path = url.toString().replace('\\', '/');
            URL with = url;
            for (Map.Entry<String, String[]> replacement : byFolder.entrySet()) {
                String library = replacement.getKey();
                if (!path.contains(library)) continue;
                found.add(library);
                if (!path.contains(library + replacement.getValue()[1] + "/")) {
                    with = Paths.get(replacement.getValue()[2]).toUri().toURL();
                    log("replacing " + url + " with " + with);
                    replaced++;
                }
                break;
            }
            urls.add(with);
        }
        for (Map.Entry<String, String[]> replacement : byFolder.entrySet()) {
            if (found.contains(replacement.getKey())) continue;
            URL dawn = Paths.get(replacement.getValue()[2]).toUri().toURL();
            log("adding " + dawn + ", which the game doesn't have");
            urls.add(dawn);
            replaced++;
        }
        Field ucp = URLClassLoader.class.getDeclaredField("ucp");
        ucp.setAccessible(true);
        Constructor<?> classPath = ucp.getType().getConstructor(URL[].class);
        ucp.set(system, classPath.newInstance((Object) urls.toArray(new URL[0])));
        return replaced;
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

    /**
     * The jar's files, without META-INF, into the folder, executable (Dawn's browser starts helper programs from
     * there); a file already there with the same size is kept.
     */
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
                out.toFile().setExecutable(true, false);
                count++;
            }
        }
        return count;
    }

    private static void log(String message) {
        System.err.println("[dawn-classpath] " + message);
    }
}
