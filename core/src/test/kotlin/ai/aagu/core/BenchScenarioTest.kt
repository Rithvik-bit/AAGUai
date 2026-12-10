package ai.aagu.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Replays every CSV in bench/scenarios through RiskEngine and checks the expected level. */
class BenchScenarioTest {

    private val dir = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "bench/scenarios") }
        .first { it.isDirectory }

    @Test fun `all bench scenarios reach their expected level`() {
        val files = dir.listFiles { f -> f.extension == "csv" }!!.sortedBy { it.name }
        assertTrue(files.isNotEmpty(), "no scenarios in $dir")
        val failures = files.mapNotNull { f ->
            val (expected, events) = parse(f)
            val engine = RiskEngine()
            val got = events.map(engine::onEvent).last().level
            if (got == expected) null else "${f.name}: expected $expected, got $got"
        }
        assertEquals(emptyList(), failures)
    }

    private fun parse(f: File): Pair<RiskLevel, List<ScamEvent>> {
        val lines = f.readLines().filter { it.isNotBlank() }
        val expected = lines.first { it.startsWith("# expect:") }
            .substringAfter(":").trim().let(RiskLevel::valueOf)
        val rows = lines.filterNot { it.startsWith("#") }.drop(1) // drop header
        val events = rows.map { line ->
            val c = line.split(",")
            require(c.size == 7) { "${f.name}: need 7 columns, got ${c.size}: $line" }
            fun list(s: String) = s.split("|").map(String::trim).filter(String::isNotEmpty)
            ScamEvent(
                type = EventType.valueOf(c[1].trim()),
                source = c[2].trim(),
                timestamp = c[0].trim().toLong() * 60_000L,
                score = c[3].trim().toFloat(),
                reasons = list(c[6]),
                subject = c[4].trim().ifEmpty { null },
                links = list(c[5]),
            )
        }
        return expected to events
    }
}
