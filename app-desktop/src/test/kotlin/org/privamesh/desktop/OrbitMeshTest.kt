package org.privamesh.desktop

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The mesh texture, against the numbers the iOS view produces.
 *
 * The point field comes from a seeded LCG on both platforms. Kotlin has no
 * unsigned overflow by default and Swift needs `&*` for it, so this is exactly
 * the kind of port that silently diverges and leaves the desktop wearing a
 * different skin from the phones.
 */
class OrbitMeshTest {

    /** Printed from OrbitMeshBackground.swift's generator, first six points. */
    private val fromSwift = listOf(
        0.328262647f to 0.015267015f,
        0.501684576f to 0.817394603f,
        0.041727247f to 0.151014397f,
        0.949357149f to 0.798108685f,
        0.060118023f to 0.825846423f,
        0.015650571f to 0.835089256f,
    )

    @Test
    fun `the point field matches the one iOS generates`() {
        fromSwift.forEachIndexed { index, (x, y) ->
            val point = OrbitMesh.points[index]
            assertTrue(abs(point.x - x) < 1e-6f, "point $index x: ${point.x} vs $x")
            assertTrue(abs(point.y - y) < 1e-6f, "point $index y: ${point.y} vs $y")
        }
    }

    @Test
    fun `the field is the size the design calls for and stays inside the frame`() {
        assertEquals(30, OrbitMesh.points.size)
        OrbitMesh.points.forEach {
            assertTrue(it.x in 0f..1f && it.y in 0f..1f, "point outside the unit square: $it")
        }
    }

    @Test
    fun `every point is wired in, and no edge is drawn twice`() {
        val wired = OrbitMesh.edges.flatMap { listOf(it.first, it.second) }.toSet()
        assertEquals(OrbitMesh.points.indices.toSet(), wired, "a stray point reads as a speck, not a mesh")

        assertEquals(OrbitMesh.edges.size, OrbitMesh.edges.toSet().size, "duplicate edge")
        OrbitMesh.edges.forEach { (a, b) ->
            assertTrue(a < b, "edges are stored low-to-high so duplicates collapse")
        }
    }

    /** Two reads of the same field: nothing here may depend on run order or time. */
    @Test
    fun `the texture does not change between reads`() {
        assertEquals(OrbitMesh.points, OrbitMesh.points)
        assertEquals(OrbitMesh.edges, OrbitMesh.edges)
    }
}
