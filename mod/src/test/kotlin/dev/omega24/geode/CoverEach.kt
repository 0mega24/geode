package dev.omega24.geode

import org.jacoco.core.analysis.Analyzer
import org.jacoco.core.analysis.CoverageBuilder
import org.jacoco.core.analysis.ICounter
import org.jacoco.core.tools.ExecFileLoader
import org.junit.platform.engine.TestExecutionResult
import org.junit.platform.engine.support.descriptor.ClassSource
import org.junit.platform.launcher.TestExecutionListener
import org.junit.platform.launcher.TestIdentifier
import java.io.File

/** Writes the lines that each test class runs, one file for each class. Needs the JaCoCo agent. */
class CoverEach : TestExecutionListener {
    private val out = System.getProperty("geode.cover")?.let(::File)
    private val agent by lazy {
        val runtime = Class.forName("org.jacoco.agent.rt.RT").getMethod("getAgent").invoke(null)
        val dump = Class.forName("org.jacoco.agent.rt.IAgent").getMethod("getExecutionData", Boolean::class.java)
        return@lazy { dump.invoke(runtime, true) as ByteArray }
    }
    private val begun = HashMap<String, Long>()

    override fun executionStarted(test: TestIdentifier) {
        begun[test.uniqueId] = System.nanoTime()
    }

    override fun executionFinished(test: TestIdentifier, result: TestExecutionResult) {
        val source = test.source.orElse(null) as? ClassSource ?: return
        if (out == null) return
        val millis = (System.nanoTime() - begun.getValue(test.uniqueId)) / 1_000_000
        val data = ExecFileLoader().apply { load(agent().inputStream()) }
        val builder = CoverageBuilder()
        val analyzer = Analyzer(data.executionDataStore, builder)
        System
            .getProperty("geode.classes")
            .split(File.pathSeparator)
            .map(::File)
            .filter { it.exists() }
            .forEach(analyzer::analyzeAll)
        val lines = builder.sourceFiles.flatMap { file ->
            (file.firstLine..file.lastLine)
                .filter { it > 0 && file.getLine(it).status !in listOf(ICounter.EMPTY, ICounter.NOT_COVERED) }
                .map { "${file.packageName}/${file.name}:$it" }
        }
        val all = builder.sourceFiles.sumOf { it.lineCounter.totalCount }
        out.mkdirs()
        out.resolve(source.className.substringAfterLast('.')).writeText("$millis $all\n" + lines.joinToString("\n"))
    }
}
