package com.example.ar

import com.example.model.WeaponId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved vertex layout: [px, py, pz, nx, ny, nz, r, g, b, emissive] = 10 floats per vertex.
 */
class ProceduralMesh(val buffer: FloatBuffer, val vertexCount: Int)

class MeshBuilder {
    private val data = ArrayList<Float>(1536)

    private fun pushVert(
        px: Float, py: Float, pz: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
        emissive: Float
    ) {
        data.add(px); data.add(py); data.add(pz)
        data.add(nx); data.add(ny); data.add(nz)
        data.add(r); data.add(g); data.add(b)
        data.add(emissive)
    }

    fun addTri(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float, emissive: Float = 0f
    ) {
        val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
        val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        pushVert(x1, y1, z1, nx, ny, nz, r, g, b, emissive)
        pushVert(x2, y2, z2, nx, ny, nz, r, g, b, emissive)
        pushVert(x3, y3, z3, nx, ny, nz, r, g, b, emissive)
    }

    fun addQuad(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        x4: Float, y4: Float, z4: Float,
        r: Float, g: Float, b: Float, emissive: Float = 0f
    ) {
        addTri(x1, y1, z1, x2, y2, z2, x3, y3, z3, r, g, b, emissive)
        addTri(x1, y1, z1, x3, y3, z3, x4, y4, z4, r, g, b, emissive)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        colorHex: Long, emissive: Float = 0f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, emissive)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, emissive)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, emissive)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, emissive)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, emissive)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, emissive)
    }

    fun addCylinderY(
        cx: Float, cy: Float, cz: Float,
        radiusBottom: Float, radiusTop: Float, height: Float,
        segments: Int, colorHex: Long, emissive: Float = 0f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        val y0 = cy - height * 0.5f
        val y1 = cy + height * 0.5f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val x0b = cx + cos(a0).toFloat() * radiusBottom
            val z0b = cz + sin(a0).toFloat() * radiusBottom
            val x1b = cx + cos(a1).toFloat() * radiusBottom
            val z1b = cz + sin(a1).toFloat() * radiusBottom
            val x0t = cx + cos(a0).toFloat() * radiusTop
            val z0t = cz + sin(a0).toFloat() * radiusTop
            val x1t = cx + cos(a1).toFloat() * radiusTop
            val z1t = cz + sin(a1).toFloat() * radiusTop
            addQuad(x0b, y0, z0b, x1b, y0, z1b, x1t, y1, z1t, x0t, y1, z0t, r, g, b, emissive)
            if (radiusTop > 0.002f) addTri(cx, y1, cz, x1t, y1, z1t, x0t, y1, z0t, r, g, b, emissive)
            if (radiusBottom > 0.002f) addTri(cx, y0, cz, x0b, y0, z0b, x1b, y0, z1b, r, g, b, emissive)
        }
    }

    fun addOpenConeY(
        cx: Float, topY: Float, cz: Float,
        topR: Float, botR: Float, height: Float,
        segments: Int, colorHex: Long, emissive: Float = 0.9f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        val botY = topY - height
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val x0t = cx + cos(a0).toFloat() * topR; val z0t = cz + sin(a0).toFloat() * topR
            val x1t = cx + cos(a1).toFloat() * topR; val z1t = cz + sin(a1).toFloat() * topR
            val x0b = cx + cos(a0).toFloat() * botR; val z0b = cz + sin(a0).toFloat() * botR
            val x1b = cx + cos(a1).toFloat() * botR; val z1b = cz + sin(a1).toFloat() * botR
            addQuad(x0b, botY, z0b, x1b, botY, z1b, x1t, topY, z1t, x0t, topY, z0t, r, g, b, emissive)
        }
    }

    fun addBarrelZ(
        cx: Float, cy: Float, cz: Float,
        radius: Float, length: Float,
        segments: Int, colorHex: Long, emissive: Float = 0f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        val z0 = cz - length * 0.5f
        val z1 = cz + length * 0.5f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val x0 = cx + cos(a0).toFloat() * radius
            val y0 = cy + sin(a0).toFloat() * radius
            val x1 = cx + cos(a1).toFloat() * radius
            val y1 = cy + sin(a1).toFloat() * radius
            addQuad(x0, y0, z1, x1, y1, z1, x1, y1, z0, x0, y0, z0, r, g, b, emissive)
            addTri(cx, cy, z0, x0, y0, z0, x1, y1, z0, r, g, b, emissive)
            addTri(cx, cy, z1, x1, y1, z1, x0, y0, z1, r, g, b, emissive)
        }
    }

    fun addOctahedron(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        colorHex: Long, emissive: Float = 0f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        val top = floatArrayOf(cx, cy + ry, cz)
        val bot = floatArrayOf(cx, cy - ry, cz)
        val px = floatArrayOf(cx + rx, cy, cz)
        val nx = floatArrayOf(cx - rx, cy, cz)
        val pz = floatArrayOf(cx, cy, cz + rz)
        val nz = floatArrayOf(cx, cy, cz - rz)
        val faces = arrayOf(
            Triple(top, pz, px), Triple(top, px, nz), Triple(top, nz, nx), Triple(top, nx, pz),
            Triple(bot, px, pz), Triple(bot, nz, px), Triple(bot, nx, nz), Triple(bot, pz, nx)
        )
        for ((a, bV, c) in faces) {
            addTri(a[0], a[1], a[2], bV[0], bV[1], bV[2], c[0], c[1], c[2], r, g, b, emissive)
        }
    }

    fun addDiscXZ(
        cx: Float, cy: Float, cz: Float,
        radius: Float, segments: Int, colorHex: Long, emissive: Float = 0.2f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            addTri(
                cx, cy, cz,
                cx + cos(a1).toFloat() * radius, cy, cz + sin(a1).toFloat() * radius,
                cx + cos(a0).toFloat() * radius, cy, cz + sin(a0).toFloat() * radius,
                r, g, b, emissive
            )
        }
    }

    fun addRingXZ(
        cx: Float, cy: Float, cz: Float,
        innerR: Float, outerR: Float,
        segments: Int, colorHex: Long, emissive: Float = 0.9f
    ) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        for (i in 0 until segments) {
            val a0 = (i.toDouble() / segments) * 2.0 * PI
            val a1 = ((i + 1).toDouble() / segments) * 2.0 * PI
            val c0 = cos(a0).toFloat(); val s0 = sin(a0).toFloat()
            val c1 = cos(a1).toFloat(); val s1 = sin(a1).toFloat()
            addQuad(
                cx + c0 * innerR, cy, cz + s0 * innerR,
                cx + c0 * outerR, cy, cz + s0 * outerR,
                cx + c1 * outerR, cy, cz + s1 * outerR,
                cx + c1 * innerR, cy, cz + s1 * innerR,
                r, g, b, emissive
            )
        }
    }

    fun addShieldDome(radius: Float, rings: Int, segs: Int, colorHex: Long): Unit {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        for (lat in 0 until rings) {
            val phi0 = -PI * 0.45 + (lat.toDouble() / rings) * PI * 0.95
            val phi1 = -PI * 0.45 + ((lat + 1).toDouble() / rings) * PI * 0.95
            val y0 = sin(phi0).toFloat() * radius; val r0 = cos(phi0).toFloat() * radius
            val y1 = sin(phi1).toFloat() * radius; val r1 = cos(phi1).toFloat() * radius
            for (s in 0 until segs) {
                val t0 = (s.toDouble() / segs) * 2.0 * PI
                val t1 = ((s + 1).toDouble() / segs) * 2.0 * PI
                addQuad(
                    cos(t0).toFloat() * r0, y0, sin(t0).toFloat() * r0,
                    cos(t1).toFloat() * r0, y0, sin(t1).toFloat() * r0,
                    cos(t1).toFloat() * r1, y1, sin(t1).toFloat() * r1,
                    cos(t0).toFloat() * r1, y1, sin(t0).toFloat() * r1,
                    r, g, b, 0.95f
                )
            }
        }
    }

    fun build(): ProceduralMesh {
        val arr = FloatArray(data.size)
        for (i in data.indices) arr[i] = data[i]
        val buf = ByteBuffer.allocateDirect(arr.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(arr)
                position(0)
            }
        return ProceduralMesh(buf, arr.size / 10)
    }
}

object MeshLibrary {

    /**
     * Heavy articulated quad-rotor Combat Drone with armored canopy, rear battery pack,
     * twin landing skids, 4 ducted turbine shrouds, dual LED strobe beacons, and crit eye!
     */
    fun buildDroneMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        val hull = 0x223047L
        val darkMetal = 0x101827L
        val armorLight = 0x3A4B66L

        // Sculpted main fuselage & upper armored canopy
        addOctahedron(0f, 0.02f, 0f, 0.50f, 0.24f, 0.52f, hull, 0.08f)
        addBox(0f, 0.08f, -0.04f, 0.62f, 0.18f, 0.58f, darkMetal, 0.05f)
        addBox(0f, 0.20f, 0.02f, 0.42f, 0.09f, 0.40f, armorLight, 0.10f)
        // Rear battery cell pack with glowing charge bar
        addBox(0f, 0.06f, -0.38f, 0.34f, 0.15f, 0.22f, darkMetal, 0.06f)
        addBox(0f, 0.10f, -0.495f, 0.24f, 0.05f, 0.03f, accentHex, 1.0f)
        // Twin antenna masts + top GPS dome
        addCylinderY(0f, 0.26f, -0.06f, 0.09f, 0.07f, 0.07f, 8, armorLight, 0.10f)
        addCylinderY(-0.12f, 0.38f, -0.18f, 0.016f, 0.010f, 0.28f, 6, accentHex, 0.9f)
        addCylinderY(0.12f, 0.36f, -0.18f, 0.016f, 0.010f, 0.22f, 6, accentHex, 0.9f)
        // Armored landing skids beneath hull
        addBox(-0.30f, -0.24f, 0f, 0.05f, 0.04f, 0.64f, darkMetal, 0.05f)
        addBox(0.30f, -0.24f, 0f, 0.05f, 0.04f, 0.64f, darkMetal, 0.05f)
        addBox(-0.24f, -0.14f, 0.16f, 0.04f, 0.18f, 0.05f, armorLight, 0.06f)
        addBox(0.24f, -0.14f, 0.16f, 0.04f, 0.18f, 0.05f, armorLight, 0.06f)
        addBox(-0.24f, -0.14f, -0.16f, 0.04f, 0.18f, 0.05f, armorLight, 0.06f)
        addBox(0.24f, -0.14f, -0.16f, 0.04f, 0.18f, 0.05f, armorLight, 0.06f)

        // 4 outrigger arms + heavy ducted motor pods + stator rings
        val offsets = arrayOf(
            Pair(-0.78f, 0.38f), Pair(0.78f, 0.38f),
            Pair(-0.78f, -0.38f), Pair(0.78f, -0.38f)
        )
        for ((ox, oz) in offsets) {
            addBox(ox * 0.56f, 0.03f, oz * 0.56f, 0.52f, 0.07f, 0.11f, hull, 0.06f)
            addBox(ox * 0.56f, 0.07f, oz * 0.56f, 0.38f, 0.02f, 0.03f, accentHex, 0.85f)
            addCylinderY(ox, 0.04f, oz, 0.19f, 0.23f, 0.15f, 12, darkMetal, 0.08f)
            addRingXZ(ox, 0.12f, oz, 0.18f, 0.25f, 14, accentHex, 0.95f)
            addCylinderY(ox, -0.06f, oz, 0.08f, 0.13f, 0.11f, 8, accentHex, 1.0f)
        }
        // Front optical Crit Core Eye (+Z faces player)
        addBox(0f, 0.04f, 0.34f, 0.34f, 0.16f, 0.12f, darkMetal, 0.08f)
        addOctahedron(0f, 0.04f, 0.43f, 0.13f, 0.12f, 0.11f, 0xFACC15L, 1.0f)
        addBox(-0.24f, 0.05f, 0.32f, 0.06f, 0.04f, 0.04f, 0xF43F5EL, 1.0f)
        addBox(0.24f, 0.05f, 0.32f, 0.06f, 0.04f, 0.04f, 0x22C55EL, 1.0f)
    }.build()

    /**
     * Independent gimbaled under-slung dual-barrel drone turret that tracks the player!
     */
    fun buildDroneTurretMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        addCylinderY(0f, 0f, 0f, 0.10f, 0.12f, 0.12f, 8, 0x1E293BL, 0.08f)
        addBox(0f, -0.08f, 0.04f, 0.22f, 0.12f, 0.24f, 0x0F172AL, 0.10f)
        addBarrelZ(-0.07f, -0.08f, 0.26f, 0.032f, 0.34f, 8, accentHex, 0.92f)
        addBarrelZ(0.07f, -0.08f, 0.26f, 0.032f, 0.34f, 8, accentHex, 0.92f)
        addBox(0f, -0.08f, 0.18f, 0.08f, 0.06f, 0.05f, 0xFACC15L, 1.0f)
    }.build()

    fun buildSingleRotorBladeMesh(accentHex: Long = 0x38BDF8L): ProceduralMesh = MeshBuilder().apply {
        addCylinderY(0f, 0.01f, 0f, 0.048f, 0.036f, 0.06f, 8, accentHex, 0.95f)
        addBox(0f, 0.025f, 0f, 0.44f, 0.016f, 0.048f, 0xE2E8F0L, 0.55f)
        addBox(0f, 0.025f, 0f, 0.048f, 0.016f, 0.44f, 0xE2E8F0L, 0.55f)
    }.build()

    fun buildRotorBlurDiscMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        addRingXZ(0f, 0.02f, 0f, 0.06f, 0.23f, 14, accentHex, 0.72f)
    }.build()

    /**
     * Downward plasma thruster plume cone scaled dynamically by live drone throttle!
     */
    fun buildThrusterConeMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        addOpenConeY(0f, 0f, 0f, 0.10f, 0.02f, 0.38f, 8, accentHex, 1.0f)
    }.build()

    /**
     * Volumetric searchlight / scanning cone suspended beneath drones.
     */
    fun buildScanConeMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        addOpenConeY(0f, 0f, 0f, 0.14f, 1.35f, 3.2f, 14, accentHex, 0.85f)
    }.build()

    /**
     * Sleek agile swept-wing stealth Scout Drone with twin tilt thrusters & vertical fins.
     */
    fun buildScoutDroneMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        val hull = 0x162033L
        val trim = 0x334155L
        addOctahedron(0f, 0.02f, 0.06f, 0.34f, 0.16f, 0.54f, hull, 0.14f)
        addBox(-0.46f, 0.02f, -0.06f, 0.56f, 0.045f, 0.24f, trim, 0.16f)
        addBox(0.46f, 0.02f, -0.06f, 0.56f, 0.045f, 0.24f, trim, 0.16f)
        // Twin vertical tail fins
        addBox(-0.24f, 0.16f, -0.34f, 0.035f, 0.22f, 0.24f, trim, 0.18f)
        addBox(0.24f, 0.16f, -0.34f, 0.035f, 0.22f, 0.24f, trim, 0.18f)
        addBarrelZ(-0.68f, 0.02f, -0.08f, 0.095f, 0.36f, 10, accentHex, 0.95f)
        addBarrelZ(0.68f, 0.02f, -0.08f, 0.095f, 0.36f, 10, accentHex, 0.95f)
        addOctahedron(0f, 0.02f, 0.46f, 0.13f, 0.12f, 0.13f, 0x22D3EEL, 1.0f)
    }.build()

    /**
     * NEW! Aegis Shield Support Drone — spherical crystalline core encircled by floating emitter fins.
     */
    fun buildShieldDroneMesh(accentHex: Long = 0x38BDF8L): ProceduralMesh = MeshBuilder().apply {
        addOctahedron(0f, 0f, 0f, 0.38f, 0.42f, 0.38f, 0x0F2544L, 0.22f)
        addOctahedron(0f, 0f, 0f, 0.22f, 0.26f, 0.22f, accentHex, 1.0f)
        // 4 floating emitter petals
        addBox(0f, 0.44f, 0f, 0.22f, 0.10f, 0.22f, 0xE0F2FEL, 0.85f)
        addBox(0f, -0.44f, 0f, 0.22f, 0.10f, 0.22f, 0xE0F2FEL, 0.85f)
        addBox(-0.52f, 0f, 0f, 0.16f, 0.46f, 0.16f, 0x334155L, 0.18f)
        addBox(0.52f, 0f, 0f, 0.16f, 0.46f, 0.16f, 0x334155L, 0.18f)
        addBox(-0.52f, 0f, 0.10f, 0.08f, 0.32f, 0.04f, accentHex, 1.0f)
        addBox(0.52f, 0f, 0.10f, 0.08f, 0.32f, 0.04f, accentHex, 1.0f)
    }.build()

    /**
     * NEW! Micro Swarm Tri-Rotor Hunter Drone — tiny, aggressive, unmistakable glowing orange/crimson core.
     */
    fun buildMicroSwarmMesh(accentHex: Long = 0xFB923CL): ProceduralMesh = MeshBuilder().apply {
        addOctahedron(0f, 0f, 0f, 0.26f, 0.16f, 0.28f, 0x1E293BL, 0.16f)
        addOctahedron(0f, 0.02f, 0.22f, 0.11f, 0.09f, 0.09f, accentHex, 1.0f)
        for (i in 0 until 3) {
            val a = i * (2.0 * PI / 3.0) + PI / 2.0
            val ox = cos(a).toFloat() * 0.40f
            val oz = sin(a).toFloat() * 0.40f
            addBox(ox * 0.5f, 0.01f, oz * 0.5f, 0.24f, 0.045f, 0.06f, 0x334155L, 0.10f)
            addCylinderY(ox, 0.03f, oz, 0.11f, 0.13f, 0.08f, 8, accentHex, 0.90f)
        }
    }.build()

    /**
     * Translucent 3D protective shield dome rendered in Pass 2 (additive/transparent).
     */
    fun buildShieldDomeMesh(radius: Float, colorHex: Long): ProceduralMesh = MeshBuilder().apply {
        addShieldDome(radius, 5, 12, colorHex)
    }.build()

    /**
     * Heavy armored bipedal Tactical Mech / Robot.
     */
    fun buildRobotMesh(teamHex: Long): ProceduralMesh = MeshBuilder().apply {
        val steel = 0x2A3852L
        val dark = 0x101828L
        addBox(-0.22f, 0.46f, 0f, 0.24f, 0.78f, 0.26f, dark, 0.06f)
        addBox(0.22f, 0.46f, 0f, 0.24f, 0.78f, 0.26f, dark, 0.06f)
        addBox(-0.22f, 0.08f, 0.06f, 0.26f, 0.16f, 0.36f, steel, 0.08f)
        addBox(0.22f, 0.08f, 0.06f, 0.26f, 0.16f, 0.36f, steel, 0.08f)
        addBox(0f, 0.92f, 0f, 0.62f, 0.18f, 0.34f, steel, 0.08f)
        addBox(0f, 1.36f, 0f, 0.78f, 0.72f, 0.48f, steel, 0.12f)
        addOctahedron(0f, 1.36f, 0.27f, 0.18f, 0.18f, 0.12f, teamHex, 1.0f)
        addBox(-0.56f, 1.62f, 0.06f, 0.28f, 0.28f, 0.38f, dark, 0.12f)
        addBox(0.56f, 1.62f, 0.06f, 0.28f, 0.28f, 0.38f, dark, 0.12f)
        addBarrelZ(-0.56f, 1.64f, 0.34f, 0.058f, 0.38f, 8, teamHex, 0.95f)
        addBarrelZ(0.56f, 1.64f, 0.34f, 0.058f, 0.38f, 8, teamHex, 0.95f)
        addBox(0f, 1.88f, 0f, 0.38f, 0.26f, 0.34f, dark, 0.12f)
        addBox(0f, 1.89f, 0.18f, 0.28f, 0.09f, 0.06f, 0xFACC15L, 1.0f)
    }.build()

    /**
     * Towering Valkyrie Overlord airborne dreadnought Boss!
     */
    fun buildBossMesh(): ProceduralMesh = MeshBuilder().apply {
        val armor = 0x25203DL
        val gold = 0xFBBF24L
        val crimson = 0xF43F5EL
        addOctahedron(0f, 0.14f, 0f, 0.88f, 0.68f, 0.76f, armor, 0.18f)
        addOctahedron(0f, 0.14f, 0.64f, 0.28f, 0.28f, 0.24f, gold, 1.0f)
        addBox(-1.18f, 0.18f, -0.05f, 0.92f, 0.22f, 0.48f, armor, 0.16f)
        addBox(1.18f, 0.18f, -0.05f, 0.92f, 0.22f, 0.48f, armor, 0.16f)
        addBarrelZ(-1.42f, 0.08f, 0.38f, 0.12f, 0.76f, 10, crimson, 0.95f)
        addBarrelZ(1.42f, 0.08f, 0.38f, 0.12f, 0.76f, 10, crimson, 0.95f)
        addBox(-0.38f, 0.76f, 0f, 0.10f, 0.48f, 0.16f, gold, 0.95f)
        addBox(0f, 0.88f, 0f, 0.12f, 0.64f, 0.18f, crimson, 1.0f)
        addBox(0.38f, 0.76f, 0f, 0.10f, 0.48f, 0.16f, gold, 0.95f)
        addCylinderY(-1.1f, -0.06f, -0.15f, 0.16f, 0.22f, 0.20f, 10, gold, 0.92f)
        addCylinderY(1.1f, -0.06f, -0.15f, 0.16f, 0.22f, 0.20f, 10, gold, 0.92f)
    }.build()

    fun buildBossHaloMesh(radius: Float, colorHex: Long): ProceduralMesh = MeshBuilder().apply {
        addRingXZ(0f, 0f, 0f, radius - 0.10f, radius, 26, colorHex, 0.95f)
    }.build()

    /**
     * Articulated 3D Tactical Opponent Operator (feet at y = 0, head ~1.52..1.86).
     */
    fun buildOperatorMesh(teamHex: Long): ProceduralMesh = MeshBuilder().apply {
        val suit = 0x1D283EL
        val armor = 0x33415CL
        val boot = 0x0F172AL
        addBox(-0.14f, 0.42f, 0f, 0.18f, 0.68f, 0.20f, suit, 0.05f)
        addBox(0.14f, 0.42f, 0f, 0.18f, 0.68f, 0.20f, suit, 0.05f)
        addBox(-0.14f, 0.08f, 0.04f, 0.19f, 0.16f, 0.28f, boot, 0.04f)
        addBox(0.14f, 0.08f, 0.04f, 0.19f, 0.16f, 0.28f, boot, 0.04f)
        addBox(0f, 1.10f, 0f, 0.54f, 0.66f, 0.30f, armor, 0.08f)
        addBox(0f, 1.14f, 0.16f, 0.26f, 0.28f, 0.05f, teamHex, 0.92f)
        addBox(-0.36f, 1.32f, 0f, 0.20f, 0.20f, 0.26f, suit, 0.08f)
        addBox(0.36f, 1.32f, 0f, 0.20f, 0.20f, 0.26f, suit, 0.08f)
        addBox(-0.36f, 1.00f, 0.10f, 0.14f, 0.46f, 0.16f, suit, 0.06f)
        addBox(0.34f, 1.08f, 0.22f, 0.14f, 0.16f, 0.44f, suit, 0.06f)
        addBarrelZ(0.34f, 1.08f, 0.56f, 0.036f, 0.44f, 8, teamHex, 0.85f)
        addBox(0f, 1.66f, 0f, 0.32f, 0.34f, 0.32f, armor, 0.10f)
        addBox(0f, 1.67f, 0.17f, 0.26f, 0.10f, 0.05f, 0xFACC15L, 1.0f)
    }.build()

    /**
     * Solid 3D Arena Cover Pillar (unit 1x1x1 base scaled per pillar in renderer).
     */
    fun buildUnitPillarMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0.5f, 0f, 1f, 1f, 1f, 0x162238L, 0.12f)
        addBox(0f, 0.04f, 0f, 1.08f, 0.08f, 1.08f, 0x0D1526L, 0.10f)
        addBox(0f, 0.96f, 0f, 1.06f, 0.08f, 1.06f, 0x223352L, 0.25f)
    }.build()

    fun buildMedkitMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0.42f, 0f, 0.62f, 0.46f, 0.36f, 0xE2E8F0L, 0.18f)
        addBox(0f, 0.42f, 0.19f, 0.30f, 0.10f, 0.04f, 0x22C55EL, 1.0f)
        addBox(0f, 0.42f, 0.19f, 0.10f, 0.30f, 0.04f, 0x22C55EL, 1.0f)
        addBox(0f, 0.42f, -0.19f, 0.30f, 0.10f, 0.04f, 0x22C55EL, 1.0f)
        addBox(0f, 0.42f, -0.19f, 0.10f, 0.30f, 0.04f, 0x22C55EL, 1.0f)
    }.build()

    fun buildAmmoCrateMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0.38f, 0f, 0.66f, 0.42f, 0.48f, 0x334155L, 0.12f)
        addBox(0f, 0.56f, 0f, 0.68f, 0.06f, 0.50f, 0xFACC15L, 0.92f)
        addBox(0f, 0.24f, 0f, 0.68f, 0.05f, 0.50f, 0xFACC15L, 0.85f)
    }.build()

    fun buildShieldCellMesh(): ProceduralMesh = MeshBuilder().apply {
        addOctahedron(0f, 0.58f, 0f, 0.32f, 0.48f, 0.32f, 0x38BDF8L, 0.95f)
    }.build()

    fun buildWeaponPickupMesh(accentHex: Long): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0.52f, 0f, 0.16f, 0.22f, 0.90f, 0x1E293BL, 0.15f)
        addBox(0f, 0.62f, -0.12f, 0.18f, 0.06f, 0.62f, accentHex, 0.95f)
    }.build()

    fun buildAirdropMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0.55f, 0f, 1.0f, 0.92f, 1.0f, 0xFBBF24L, 0.65f)
        addBox(0f, 0.55f, 0f, 1.06f, 0.14f, 1.06f, 0x1E293BL, 0.12f)
    }.build()

    fun buildSpikeMesh(): ProceduralMesh = MeshBuilder().apply {
        addCylinderY(0f, 0.35f, 0f, 0.36f, 0.28f, 0.68f, 6, 0x1E293BL, 0.2f)
        addOctahedron(0f, 0.88f, 0f, 0.20f, 0.32f, 0.20f, 0xF43F5EL, 1.0f)
    }.build()

    fun buildGroundRingMesh(radius: Float, colorHex: Long): ProceduralMesh = MeshBuilder().apply {
        addRingXZ(0f, 0.03f, 0f, radius - 0.18f, radius, 28, colorHex, 0.92f)
    }.build()

    fun buildGroundShadowDiscMesh(): ProceduralMesh = MeshBuilder().apply {
        addDiscXZ(0f, 0.015f, 0f, 0.85f, 16, 0x000000L, 0.0f)
    }.build()

    fun buildProjectileOrbMesh(): ProceduralMesh = MeshBuilder().apply {
        addOctahedron(0f, 0f, 0f, 0.18f, 0.18f, 0.34f, 0xFFFFFFL, 1.0f)
    }.build()

    fun buildBarQuadMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0f, 0f, 1.0f, 0.12f, 0.04f, 0xFFFFFFL, 1.0f)
    }.build()

    fun buildSparkCubeMesh(): ProceduralMesh = MeshBuilder().apply {
        addBox(0f, 0f, 0f, 0.12f, 0.12f, 0.12f, 0xFFFFFFL, 1.0f)
    }.build()

    fun buildHydraBarrelsMesh(): ProceduralMesh = MeshBuilder().apply {
        val steel = 0x475569L
        val green = 0x4ADE80L
        for (i in 0 until 6) {
            val a = i * (2.0 * PI / 6.0)
            addBarrelZ(cos(a).toFloat() * 0.074f, sin(a).toFloat() * 0.074f, -0.58f, 0.019f, 0.64f, 8, steel, 0.16f)
        }
        addCylinderY(0f, 0f, -0.34f, 0.105f, 0.105f, 0.06f, 12, green, 0.88f)
        addBox(0f, 0f, -0.78f, 0.21f, 0.21f, 0.042f, green, 0.92f)
    }.build()

    fun buildWeaponMesh(weapon: WeaponId): ProceduralMesh = MeshBuilder().apply {
        val body = 0x263449L
        val steel = 0x4B5C78L
        val dark = 0x0F172AL
        val accent = weapon.colorHex and 0xFFFFFFL
        when (weapon) {
            WeaponId.PULSE_BLASTER -> {
                addBox(0f, 0.025f, -0.14f, 0.095f, 0.115f, 0.36f, body, 0.14f)
                addBox(0f, 0.075f, -0.15f, 0.088f, 0.042f, 0.34f, steel, 0.18f)
                addBarrelZ(0f, 0.028f, -0.37f, 0.022f, 0.16f, 10, dark, 0.12f)
                addBox(0f, -0.055f, -0.08f, 0.074f, 0.056f, 0.24f, dark, 0.10f)
                addBox(0f, -0.145f, 0.00f, 0.068f, 0.17f, 0.095f, dark, 0.08f)
                addBox(-0.048f, 0.04f, -0.16f, 0.010f, 0.020f, 0.24f, accent, 0.95f)
                addBox(0.048f, 0.04f, -0.16f, 0.010f, 0.020f, 0.24f, accent, 0.95f)
                addBox(0f, 0.108f, -0.04f, 0.052f, 0.042f, 0.09f, dark, 0.15f)
                addBox(0f, 0.112f, -0.05f, 0.028f, 0.026f, 0.015f, accent, 1.0f)
            }
            WeaponId.VIPER_SMG -> {
                addBox(0f, 0.01f, -0.14f, 0.105f, 0.145f, 0.44f, body, 0.14f)
                addBox(0f, -0.09f, -0.22f, 0.078f, 0.13f, 0.13f, steel, 0.16f)
                addBox(0f, -0.17f, -0.23f, 0.048f, 0.18f, 0.08f, dark, 0.10f)
                addBox(0f, -0.26f, -0.23f, 0.052f, 0.022f, 0.09f, accent, 0.95f)
                addBarrelZ(0f, 0.03f, -0.45f, 0.028f, 0.24f, 10, dark, 0.12f)
                addBox(0f, 0.03f, -0.41f, 0.085f, 0.032f, 0.20f, accent, 1.0f)
                addBox(0f, -0.12f, 0.05f, 0.068f, 0.16f, 0.09f, dark, 0.08f)
                addBox(0f, 0.03f, 0.18f, 0.058f, 0.095f, 0.20f, steel, 0.12f)
                addBox(0f, 0.115f, -0.10f, 0.068f, 0.062f, 0.13f, dark, 0.15f)
                addBox(0f, 0.12f, -0.11f, 0.045f, 0.040f, 0.015f, accent, 1.0f)
            }
            WeaponId.BREACHER_SHOTGUN -> {
                addBox(0f, 0.01f, -0.14f, 0.125f, 0.145f, 0.50f, body, 0.14f)
                addBarrelZ(0f, 0.05f, -0.50f, 0.038f, 0.42f, 12, dark, 0.14f)
                addBarrelZ(0f, -0.02f, -0.47f, 0.030f, 0.36f, 10, steel, 0.16f)
                addBox(0f, 0.098f, -0.34f, 0.082f, 0.024f, 0.36f, accent, 0.92f)
                addBox(0f, -0.035f, -0.36f, 0.115f, 0.078f, 0.21f, accent, 0.78f)
                for (i in 0 until 3) {
                    addBarrelZ(-0.07f, 0.01f, -0.06f - i * 0.065f, 0.015f, 0.05f, 8, 0xF43F5EL, 0.95f)
                }
                addBox(0f, -0.06f, 0.20f, 0.085f, 0.14f, 0.24f, dark, 0.10f)
            }
            WeaponId.MK18_CARBINE -> {
                addBox(0f, 0.0f, -0.14f, 0.105f, 0.14f, 0.48f, body, 0.14f)
                addBox(0f, 0.015f, -0.47f, 0.088f, 0.10f, 0.34f, steel, 0.16f)
                addBarrelZ(0f, 0.02f, -0.70f, 0.024f, 0.28f, 10, dark, 0.14f)
                addBox(0f, 0.02f, -0.82f, 0.055f, 0.055f, 0.08f, accent, 0.95f)
                addBox(-0.048f, 0.015f, -0.48f, 0.010f, 0.032f, 0.28f, accent, 1.0f)
                addBox(0.048f, 0.015f, -0.48f, 0.010f, 0.032f, 0.28f, accent, 1.0f)
                addBox(0f, -0.145f, -0.18f, 0.056f, 0.21f, 0.095f, dark, 0.10f)
                addBox(0f, -0.02f, 0.20f, 0.072f, 0.12f, 0.24f, dark, 0.10f)
                addBox(0f, 0.118f, -0.09f, 0.076f, 0.082f, 0.15f, dark, 0.18f)
                addBox(0f, 0.122f, -0.10f, 0.050f, 0.050f, 0.015f, accent, 1.0f)
            }
            WeaponId.LANCER_SNIPER -> {
                addBox(0f, 0.0f, -0.20f, 0.108f, 0.14f, 0.68f, body, 0.16f)
                addBarrelZ(0f, 0.02f, -0.84f, 0.022f, 0.68f, 10, dark, 0.14f)
                addBox(-0.048f, 0.022f, -0.76f, 0.022f, 0.064f, 0.72f, steel, 0.18f)
                addBox(0.048f, 0.022f, -0.76f, 0.022f, 0.064f, 0.72f, steel, 0.18f)
                addBox(-0.052f, 0.022f, -0.76f, 0.010f, 0.028f, 0.68f, accent, 1.0f)
                addBox(0.052f, 0.022f, -0.76f, 0.010f, 0.028f, 0.68f, accent, 1.0f)
                addBarrelZ(0f, 0.145f, -0.18f, 0.048f, 0.36f, 14, dark, 0.15f)
                addBarrelZ(0f, 0.145f, -0.40f, 0.046f, 0.018f, 14, accent, 1.0f)
                addBox(0f, -0.05f, 0.24f, 0.075f, 0.14f, 0.26f, dark, 0.10f)
            }
            WeaponId.HYDRA_CANNON -> {
                addBox(0f, -0.02f, -0.08f, 0.21f, 0.20f, 0.42f, body, 0.16f)
                addCylinderY(0f, -0.16f, -0.10f, 0.125f, 0.125f, 0.16f, 12, accent, 0.82f)
                addBox(0f, 0.13f, -0.06f, 0.14f, 0.055f, 0.32f, steel, 0.20f)
                addBox(0f, -0.02f, 0.18f, 0.13f, 0.16f, 0.18f, dark, 0.12f)
            }
            WeaponId.AETHER_PLASMA -> {
                addBox(0f, 0.0f, -0.16f, 0.13f, 0.15f, 0.50f, 0x132238L, 0.18f)
                addBox(-0.072f, 0.03f, -0.49f, 0.034f, 0.078f, 0.48f, steel, 0.22f)
                addBox(0.072f, 0.03f, -0.49f, 0.034f, 0.078f, 0.48f, steel, 0.22f)
                addBox(-0.075f, 0.03f, -0.49f, 0.014f, 0.036f, 0.44f, accent, 1.0f)
                addBox(0.075f, 0.03f, -0.49f, 0.014f, 0.036f, 0.44f, accent, 1.0f)
                addOctahedron(0f, 0.035f, -0.40f, 0.062f, 0.062f, 0.15f, 0xFFFFFFL, 1.0f)
                addBox(0f, 0.12f, -0.16f, 0.045f, 0.042f, 0.22f, accent, 1.0f)
            }
            WeaponId.CHRONO_DMR -> {
                addBox(0f, 0.0f, -0.18f, 0.105f, 0.138f, 0.60f, 0x1D1938L, 0.18f)
                addBarrelZ(0f, 0.025f, -0.66f, 0.026f, 0.44f, 10, dark, 0.16f)
                addBox(0f, 0.072f, -0.48f, 0.086f, 0.034f, 0.38f, accent, 1.0f)
                addOctahedron(0f, 0.15f, -0.16f, 0.058f, 0.058f, 0.095f, 0xF5D0FEL, 1.0f)
                addBox(0f, -0.04f, 0.20f, 0.072f, 0.12f, 0.22f, steel, 0.14f)
            }
            WeaponId.NOVA_ARC -> {
                addBox(0f, 0.0f, -0.16f, 0.145f, 0.16f, 0.48f, 0x0E1F3AL, 0.18f)
                addBarrelZ(0f, 0.02f, -0.52f, 0.032f, 0.42f, 10, 0x60A5FAL, 0.95f)
                addBox(0f, 0.02f, -0.38f, 0.18f, 0.18f, 0.042f, accent, 1.0f)
                addBox(0f, 0.02f, -0.54f, 0.15f, 0.15f, 0.040f, 0x38BDF8L, 1.0f)
                addBox(0f, 0.02f, -0.69f, 0.12f, 0.12f, 0.036f, 0xFFFFFFL, 1.0f)
                addOctahedron(0f, 0.13f, -0.16f, 0.068f, 0.068f, 0.068f, 0x93C5FDL, 1.0f)
            }
        }
    }.build()
}
