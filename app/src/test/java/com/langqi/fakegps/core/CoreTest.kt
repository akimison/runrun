package com.langqi.fakegps.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoreTest {

    private val kml = """
        <kml><Document><Placemark><LineString><coordinates>
        113.0000,28.0670,0 113.0010,28.0670,0 113.0010,28.0680,0 113.0000,28.0680,0
        </coordinates></LineString></Placemark></Document></kml>
    """.trimIndent()

    @Test
    fun routeParsesAndMeasures() {
        val r = Route.fromKml(kml)
        assertEquals(4, r.points.size)
        assertTrue(r.totalMeters > 200.0)
        assertEquals(r.points[1].lat, r.pointAt(r.cumulative[1]).lat, 1e-6)
        assertEquals(0.0, r.vertexTaper(0.0), 1e-9)
        assertTrue(r.vertexTaper(r.totalMeters / 2.0) > 0.0)
    }

    @Test
    fun cadenceStaysHuman() {
        val engine = CadenceEngine(150.0, 1.02)
        var steps = 0.0
        var maxSpeed = 0.0
        var minG = 9.9
        var maxG = 0.0
        repeat(12000) {
            val s = engine.step(0.05)
            steps += s.steps
            maxSpeed = maxOf(maxSpeed, s.speed)
            minG = minOf(minG, s.accelG)
            maxG = maxOf(maxG, s.accelG)
            assertTrue(s.gyroDps in 0.0..120.0)
        }
        assertTrue("speed $maxSpeed", maxSpeed in 1.8..4.2)
        assertTrue("g $minG..$maxG", maxG in 1.5..6.0 && minG < 1.5)
        assertTrue("steps $steps", steps > 1400.0 && steps < 1600.0)
    }

    @Test
    fun nearestSnapsToLine() {
        val r = Route.fromKml(kml)
        val off = GeoPoint(28.0675, 113.0005)
        val nearest = r.nearestDistance(off)
        assertTrue(nearest >= 0.0 && nearest <= r.totalMeters)
        val anchor = r.pointAt(nearest)
        assertTrue(distanceMeters(anchor, off) < 80.0)
        assertTrue(abs(distanceMeters(r.pointAt(0.0), r.pointAt(r.totalMeters))) < 5.0)
    }
}
