package com.lookup.skyguide

import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Test d'intégration réseau : `SKY_LIVE=1 ./gradlew testDebugUnitTest --tests '*RemoteLiveTest*' -i` */
class RemoteLiveTest {
    private val catalog by lazy { Catalog.load { File("src/main/assets", it).inputStream() } }

    @Test fun liveLookups() {
        assumeTrue(System.getenv("SKY_LIVE") == "1")
        val remote = Remote(File(System.getProperty("java.io.tmpdir"), "sky-http-test"))
        remote.debugLog = { println("      [net] $it") }
        val jd = AstroMath.julianDay(System.currentTimeMillis())
        val objs = listOf(
            catalog.selectableStars.first { it.name == "Sirius" },
            catalog.dsos.first { it.shortLabel == "M13" }
        )
        for (o in objs) {
            Thread.sleep(3000)
            val d = runBlocking { remote.details(o) }
            println("### ${o.name} (${o.type}) netErr=${d.networkError}")
            println("    wiki[${d.summary?.lang}] ${d.summary?.title}: ${d.summary?.extract?.take(110)}")
            println("    photos=${d.photos.size} by source=" + d.photos.groupingBy { it.source }.eachCount())
            d.photos.take(3).forEach { println("      - ${it.source}: ${it.title.take(70)} | ${it.thumbUrl.take(90)}") }
        }
    }
}
