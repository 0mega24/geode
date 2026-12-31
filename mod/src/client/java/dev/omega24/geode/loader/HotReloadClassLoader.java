package dev.omega24.geode.loader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureClassLoader;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarInputStream;

/** Takes our own classes from one jar, and everything else, the loader too, from the game. */
final class HotReloadClassLoader extends SecureClassLoader {
    private final Map<String, byte[]> files = new HashMap<>();

    HotReloadClassLoader(byte[] jar) throws IOException {
        super(HotReloadClassLoader.class.getClassLoader());
        try (JarInputStream in = new JarInputStream(new ByteArrayInputStream(jar))) {
            for (var entry = in.getNextJarEntry(); entry != null; entry = in.getNextJarEntry()) {
                if (!entry.isDirectory()) files.put(entry.getName(), in.readAllBytes());
            }
        }
    }

    static boolean isOurs(String name) {
        return name.startsWith("dev.omega24.geode.")
                && !name.startsWith("dev.omega24.geode.loader.")
                && !name.startsWith("dev.omega24.geode.mixin.");
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!isOurs(name)) return super.loadClass(name, resolve);
        synchronized (getClassLoadingLock(name)) {
            Class<?> known = findLoadedClass(name);
            if (known != null) return known;
            byte[] code = files.remove(name.replace('.', '/') + ".class");
            // Never from the game: that would be the old code.
            if (code == null) throw new ClassNotFoundException(name);
            return defineClass(name, code, 0, code.length);
        }
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        byte[] file = files.get(name);
        return file != null ? new ByteArrayInputStream(file) : super.getResourceAsStream(name);
    }
}
