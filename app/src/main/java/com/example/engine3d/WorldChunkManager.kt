package com.example.engine3d

import com.example.game.CityWorldLayout
import com.example.game.WorldBuilding
import kotlin.math.floor
import kotlin.math.hypot

data class ChunkCoord(val cx: Int, val cz: Int)

enum class LodTier {
    LOD0_FULL,
    LOD1_MEDIUM,
    LOD2_LOW
}

data class PerfDiagnostics(
    val fps: Int = 60,
    val frameTimeMs: Float = 16.6f,
    val drawCalls: Int = 0,
    val activeChunks: Int = 0,
    val culledBuildings: Int = 0,
    val usedMemoryMb: Int = 0
)

class WorldChunkManager {
    private val chunkSize = 48f
    private val chunks: Map<ChunkCoord, List<WorldBuilding>> =
        CityWorldLayout.buildings.groupBy { b ->
            ChunkCoord(floor(b.x / chunkSize).toInt(), floor(b.z / chunkSize).toInt())
        }

    private val activeList = ArrayList<Pair<WorldBuilding, LodTier>>(96)
    var lastActiveChunkCount = 0
        private set
    var lastCulledCount = 0
        private set

    fun queryVisibleBuildings(
        camX: Float,
        camZ: Float,
        camForwardX: Float,
        camForwardZ: Float,
        drawDistance: Float
    ): List<Pair<WorldBuilding, LodTier>> {
        activeList.clear()
        val chunkRadius = (drawDistance / chunkSize).toInt() + 1
        val centerCx = floor(camX / chunkSize).toInt()
        val centerCz = floor(camZ / chunkSize).toInt()
        val maxDistSq = drawDistance * drawDistance

        var chunkHits = 0
        var culled = 0

        for (dx in -chunkRadius..chunkRadius) {
            for (dz in -chunkRadius..chunkRadius) {
                val list = chunks[ChunkCoord(centerCx + dx, centerCz + dz)] ?: continue
                chunkHits++
                for (b in list) {
                    val vx = b.x - camX
                    val vz = b.z - camZ
                    val distSq = vx * vx + vz * vz
                    if (distSq > maxDistSq) {
                        culled++
                        continue
                    }
                    // Frustum cone check with generous bounding radius for wide props
                    val boundRadius = maxOf(b.width, b.depth) * 0.7f + 8f
                    val dist = hypot(vx, vz)
                    if (dist > boundRadius) {
                        val dot = (vx * camForwardX + vz * camForwardZ) / dist
                        if (dot < 0.25f) {
                            culled++
                            continue
                        }
                    }
                    val lod = when {
                        dist < 62f -> LodTier.LOD0_FULL
                        dist < 130f -> LodTier.LOD1_MEDIUM
                        else -> LodTier.LOD2_LOW
                    }
                    activeList.add(b to lod)
                }
            }
        }
        lastActiveChunkCount = chunkHits
        lastCulledCount = culled
        return activeList
    }
}
