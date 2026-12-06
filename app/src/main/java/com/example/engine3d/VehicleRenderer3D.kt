package com.example.engine3d

import android.opengl.Matrix
import com.example.model.VehicleType

class VehicleRenderer3D(private val meshes: MeshLibrary) {
    private val baseM = FloatArray(16)
    private val partM = FloatArray(16)
    private val drawM = FloatArray(16)

    fun drawVehicle(
        shader: GlShader,
        vpMatrix: FloatArray,
        type: VehicleType,
        x: Float,
        y: Float = 0f,
        z: Float,
        rotYRad: Float,
        primaryColor: Long,
        wheelSpinDeg: Float,
        steerAngleDeg: Float,
        headlightsOn: Boolean,
        isBraking: Boolean = false,
        isReversing: Boolean = false,
        suspensionBounceY: Float = 0f,
        bodyRollDeg: Float = 0f,
        isPolicePatrol: Boolean = false,
        sirenPhaseOn: Boolean = false,
        armorLevel: Int = 1
    ) {
        Matrix.setIdentityM(baseM, 0)
        Matrix.translateM(baseM, 0, x, y + suspensionBounceY, z)
        Matrix.rotateM(baseM, 0, Math.toDegrees(rotYRad.toDouble()).toFloat(), 0f, 1f, 0f)
        if (bodyRollDeg != 0f) Matrix.rotateM(baseM, 0, bodyRollDeg, 0f, 0f, 1f)

        val headEmissive = if (headlightsOn) 0.92f else 0.1f
        val tailColor = if (isReversing) 0xFFF8FAFC else 0xFFEF4444
        val tailEmissive = when {
            isReversing -> 0.95f
            isBraking -> 0.95f
            else -> 0.45f
        }

        when (type) {
            VehicleType.AUTO_RICKSHAW -> {
                drawLocalBox(shader, vpMatrix, 0f, 0.28f, 0.1f, 1.32f, 0.62f, 2.3f, primaryColor, specular = 0.35f)
                drawLocalBox(shader, vpMatrix, 0f, 0.34f, 1.1f, 0.92f, 0.85f, 0.52f, primaryColor, specular = 0.35f)
                drawLocalBox(shader, vpMatrix, 0f, 0.92f, -0.15f, 1.28f, 0.82f, 1.85f, 0xFF1E293B)
                drawLocalBox(shader, vpMatrix, 0f, 1.74f, -0.05f, 1.32f, 0.16f, 2.05f, 0xFFFACC15)
                drawLocalBox(shader, vpMatrix, 0f, 1.15f, 0.85f, 1.12f, 0.54f, 0.08f, 0xFF93C5FD, specular = 0.65f)
                drawLocalBox(shader, vpMatrix, 0f, 0.65f, 1.37f, 0.26f, 0.20f, 0.08f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, -0.45f, 0.50f, -1.06f, 0.22f, 0.14f, 0.06f, tailColor, tailEmissive)
                drawLocalBox(shader, vpMatrix, 0.45f, 0.50f, -1.06f, 0.22f, 0.14f, 0.06f, tailColor, tailEmissive)
                drawWheel(shader, vpMatrix, 0f, 0.28f, 1.05f, 0.28f, 0.16f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, -0.66f, 0.28f, -0.82f, 0.28f, 0.16f, wheelSpinDeg, 0f)
                drawWheel(shader, vpMatrix, 0.66f, 0.28f, -0.82f, 0.28f, 0.16f, wheelSpinDeg, 0f)
            }
            VehicleType.SCOOTER -> {
                drawLocalBox(shader, vpMatrix, 0f, 0.30f, -0.15f, 0.52f, 0.36f, 1.25f, primaryColor, specular = 0.4f)
                drawLocalBox(shader, vpMatrix, 0f, 0.36f, 0.58f, 0.44f, 0.68f, 0.26f, primaryColor, specular = 0.4f)
                drawLocalBox(shader, vpMatrix, 0f, 0.68f, -0.25f, 0.42f, 0.16f, 0.72f, 0xFF3E2723)
                drawLocalBox(shader, vpMatrix, 0f, 1.02f, 0.52f, 0.66f, 0.08f, 0.12f, 0xFFCBD5E1)
                drawLocalBox(shader, vpMatrix, 0f, 0.96f, 0.64f, 0.20f, 0.18f, 0.08f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, 0f, 0.56f, -0.80f, 0.18f, 0.12f, 0.06f, tailColor, tailEmissive)
                drawWheel(shader, vpMatrix, 0f, 0.26f, 0.66f, 0.26f, 0.14f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, 0f, 0.26f, -0.68f, 0.26f, 0.14f, wheelSpinDeg, 0f)
            }
            VehicleType.BIKE -> {
                drawLocalBox(shader, vpMatrix, 0f, 0.44f, 0f, 0.40f, 0.36f, 1.35f, 0xFF1E293B)
                drawLocalBox(shader, vpMatrix, 0f, 0.78f, 0.25f, 0.46f, 0.30f, 0.74f, primaryColor, specular = 0.5f)
                drawLocalBox(shader, vpMatrix, 0f, 0.74f, -0.45f, 0.34f, 0.16f, 0.68f, 0xFF0F172A)
                drawLocalBox(shader, vpMatrix, 0f, 0.98f, 0.56f, 0.76f, 0.07f, 0.10f, 0xFFE2E8F0)
                drawLocalBox(shader, vpMatrix, 0f, 0.82f, 0.75f, 0.24f, 0.18f, 0.12f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, 0f, 0.76f, -0.82f, 0.18f, 0.10f, 0.06f, tailColor, tailEmissive)
                drawWheel(shader, vpMatrix, 0f, 0.32f, 0.78f, 0.32f, 0.15f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, 0f, 0.32f, -0.78f, 0.32f, 0.17f, wheelSpinDeg, 0f)
            }
            VehicleType.CAR -> {
                drawLocalBox(shader, vpMatrix, 0f, 0.32f, 0f, 1.74f, 0.62f, 3.95f, primaryColor, specular = 0.55f)
                drawLocalBox(shader, vpMatrix, 0f, 0.94f, -0.18f, 1.48f, 0.56f, 2.05f, 0xFF1E293B, specular = 0.65f)
                drawLocalBox(shader, vpMatrix, 0f, 1.44f, -0.22f, 1.44f, 0.08f, 1.65f, primaryColor, specular = 0.55f)
                if (armorLevel >= 2) {
                    drawLocalBox(shader, vpMatrix, 0f, 0.38f, 2.04f, 1.56f, 0.20f, 0.14f, 0xFF94A3B8)
                }
                drawLocalBox(shader, vpMatrix, -0.58f, 0.56f, 1.99f, 0.36f, 0.18f, 0.06f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, 0.58f, 0.56f, 1.99f, 0.36f, 0.18f, 0.06f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, -0.58f, 0.62f, -1.99f, 0.36f, 0.16f, 0.06f, tailColor, tailEmissive)
                drawLocalBox(shader, vpMatrix, 0.58f, 0.62f, -1.99f, 0.36f, 0.16f, 0.06f, tailColor, tailEmissive)
                drawWheel(shader, vpMatrix, -0.84f, 0.34f, 1.24f, 0.34f, 0.22f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, 0.84f, 0.34f, 1.24f, 0.34f, 0.22f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, -0.84f, 0.34f, -1.24f, 0.34f, 0.22f, wheelSpinDeg, 0f)
                drawWheel(shader, vpMatrix, 0.84f, 0.34f, -1.24f, 0.34f, 0.22f, wheelSpinDeg, 0f)
            }
            VehicleType.JEEP -> {
                drawLocalBox(shader, vpMatrix, 0f, 0.42f, 0f, 1.84f, 0.72f, 3.85f, primaryColor, specular = 0.45f)
                drawLocalBox(shader, vpMatrix, 0f, 0.56f, 1.94f, 1.32f, 0.48f, 0.08f, 0xFF1E293B)
                drawLocalBox(shader, vpMatrix, 0f, 1.14f, -0.35f, 1.68f, 0.68f, 2.10f, 0xFF0F172A)
                if (isPolicePatrol) {
                    val leftCol = if (sirenPhaseOn) 0xFFEF4444 else 0xFF3B82F6
                    val rightCol = if (sirenPhaseOn) 0xFF3B82F6 else 0xFFEF4444
                    drawLocalBox(shader, vpMatrix, -0.36f, 1.84f, -0.2f, 0.46f, 0.16f, 0.24f, leftCol, 0.95f)
                    drawLocalBox(shader, vpMatrix, 0.36f, 1.84f, -0.2f, 0.46f, 0.16f, 0.24f, rightCol, 0.95f)
                }
                drawWheel(shader, vpMatrix, 0f, 0.92f, -2.02f, 0.36f, 0.22f, 0f, 0f)
                drawLocalBox(shader, vpMatrix, -0.62f, 0.72f, 1.96f, 0.26f, 0.24f, 0.08f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, 0.62f, 0.72f, 1.96f, 0.26f, 0.24f, 0.08f, 0xFFFEF08A, headEmissive)
                drawLocalBox(shader, vpMatrix, -0.62f, 0.72f, -1.96f, 0.28f, 0.16f, 0.08f, tailColor, tailEmissive)
                drawLocalBox(shader, vpMatrix, 0.62f, 0.72f, -1.96f, 0.28f, 0.16f, 0.08f, tailColor, tailEmissive)
                drawWheel(shader, vpMatrix, -0.92f, 0.42f, 1.25f, 0.42f, 0.28f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, 0.92f, 0.42f, 1.25f, 0.42f, 0.28f, wheelSpinDeg, steerAngleDeg)
                drawWheel(shader, vpMatrix, -0.92f, 0.42f, -1.25f, 0.42f, 0.28f, wheelSpinDeg, 0f)
                drawWheel(shader, vpMatrix, 0.92f, 0.42f, -1.25f, 0.42f, 0.28f, wheelSpinDeg, 0f)
            }
        }
    }

    private fun drawLocalBox(
        shader: GlShader,
        vpMatrix: FloatArray,
        lx: Float,
        ly: Float,
        lz: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        colorHex: Long,
        emissive: Float = 0f,
        specular: Float = 0.22f
    ) {
        Matrix.setIdentityM(partM, 0)
        Matrix.translateM(partM, 0, lx, ly, lz)
        Matrix.scaleM(partM, 0, sx, sy, sz)
        Matrix.multiplyMM(drawM, 0, baseM, 0, partM, 0)
        val r = ((colorHex shr 16) and 0xFF) / 255f * emissive
        val g = ((colorHex shr 8) and 0xFF) / 255f * emissive
        val b = (colorHex and 0xFF) / 255f * emissive
        meshes.drawMesh(meshes.unitCube, shader, vpMatrix, drawM, colorHex, 1f, r, g, b, specular)
    }

    private fun drawWheel(
        shader: GlShader,
        vpMatrix: FloatArray,
        lx: Float,
        ly: Float,
        lz: Float,
        radius: Float,
        width: Float,
        spinDeg: Float,
        steerDeg: Float
    ) {
        Matrix.setIdentityM(partM, 0)
        Matrix.translateM(partM, 0, lx, ly, lz)
        if (steerDeg != 0f) Matrix.rotateM(partM, 0, steerDeg, 0f, 1f, 0f)
        if (spinDeg != 0f) Matrix.rotateM(partM, 0, spinDeg, 1f, 0f, 0f)
        Matrix.rotateM(partM, 0, 90f, 0f, 0f, 1f)
        Matrix.translateM(partM, 0, 0f, -width * 0.5f, 0f)
        Matrix.scaleM(partM, 0, radius * 2f, width, radius * 2f)
        Matrix.multiplyMM(drawM, 0, baseM, 0, partM, 0)
        meshes.drawMesh(meshes.cylinder, shader, vpMatrix, drawM, 0xFF111827, specular = 0.1f)

        Matrix.setIdentityM(partM, 0)
        Matrix.translateM(partM, 0, lx, ly, lz)
        if (steerDeg != 0f) Matrix.rotateM(partM, 0, steerDeg, 0f, 1f, 0f)
        Matrix.rotateM(partM, 0, 90f, 0f, 0f, 1f)
        Matrix.translateM(partM, 0, 0f, -width * 0.55f, 0f)
        Matrix.scaleM(partM, 0, radius * 1.1f, width * 1.1f, radius * 1.1f)
        Matrix.multiplyMM(drawM, 0, baseM, 0, partM, 0)
        meshes.drawMesh(meshes.cylinder, shader, vpMatrix, drawM, 0xFFCBD5E1, specular = 0.5f)
    }
}
