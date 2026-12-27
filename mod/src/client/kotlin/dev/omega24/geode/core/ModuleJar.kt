package dev.omega24.geode.core

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.SecureClassLoader
import java.util.jar.JarInputStream

/**
 * Loads one module from the bytes of its jar. Nothing stays open on disk, so the file can be replaced
 * while its old code still runs. Dropping the loader is what frees the module's memory.
 */
class ModuleJar(bytes: ByteArray) : SecureClassLoader(ModuleJar::class.java.classLoader) {
    val id: String
    private val files = HashMap<String, ByteArray>()

    init {
        JarInputStream(ByteArrayInputStream(bytes)).use { jar ->
            id = requireNotNull(jar.manifest?.mainAttributes?.getValue("Geode-Module")) { "not a Geode module" }
            generateSequence(jar::getNextJarEntry).filterNot { it.isDirectory }.forEach {
                files[it.name] = jar.readBytes()
            }
        }
    }

    fun create(): Module =
        (loadClass("dev.omega24.geode.module.$id.Main").getDeclaredConstructor().newInstance() as Module).also {
            it.id = id
        }

    override fun findClass(name: String): Class<*> {
        val code = files.remove(name.replace('.', '/') + ".class") ?: throw ClassNotFoundException(name)
        return defineClass(name, code, 0, code.size)
    }

    override fun getResourceAsStream(name: String): InputStream? =
        files[name]?.inputStream() ?: super.getResourceAsStream(name)
}
