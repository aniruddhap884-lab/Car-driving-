package com.example.world

import com.example.traffic.TrafficVehicleType

/**
 * Shared GPU-uploaded 3D mesh library for living Kolkata traffic, trams, pedestrians,
 * and live traffic signal lights. Built once on the GL thread with zero per-frame allocations.
 *
 * Uses the Soft Cinematic 3D Cartoon Art Direction (addSoftBox bevels, pastel-balanced colors,
 * dark soft glass, and lean Far-LOD silhouettes for Dimensity 6300 performance).
 */
class TrafficMeshLibrary {

    class VehicleMeshBundle(
        val paintBody: GlMesh,
        val trimBody: GlMesh,
        val brakeLights: GlMesh,
        val farLod: GlMesh,
        val shadowHalfW: Float,
        val shadowHalfL: Float,
        val boundingRadius: Float
    ) {
        fun upload() {
            paintBody.uploadToGpu()
            trimBody.uploadToGpu()
            brakeLights.uploadToGpu()
            farLod.uploadToGpu()
        }

        fun release() {
            paintBody.release()
            trimBody.release()
            brakeLights.release()
            farLod.release()
        }
    }

    val vehicles: Map<TrafficVehicleType, VehicleMeshBundle> = mapOf(
        TrafficVehicleType.TAXI to buildAmbassadorTaxi(),
        TrafficVehicleType.MODERN_CAR to buildModernCar(),
        TrafficVehicleType.BUS to buildKolkataBus(),
        TrafficVehicleType.AUTO_RICKSHAW to buildAutoRickshaw(),
        TrafficVehicleType.DELIVERY_VAN to buildDeliveryVan(),
        TrafficVehicleType.TRAM to buildKolkataTram()
    )

    val pedestrianShirtMesh: GlMesh = buildPedestrianShirt()
    val pedestrianBaseMesh: GlMesh = buildPedestrianBase()
    val pedestrianFarMesh: GlMesh = buildPedestrianFar()
    val signalLampBox: GlMesh = buildSignalLampBox()

    fun upload() {
        for (bundle in vehicles.values) bundle.upload()
        pedestrianShirtMesh.uploadToGpu()
        pedestrianBaseMesh.uploadToGpu()
        pedestrianFarMesh.uploadToGpu()
        signalLampBox.uploadToGpu()
    }

    fun release() {
        for (bundle in vehicles.values) bundle.release()
        pedestrianShirtMesh.release()
        pedestrianBaseMesh.release()
        pedestrianFarMesh.release()
        signalLampBox.release()
    }

    private fun buildAmbassadorTaxi(): VehicleMeshBundle {
        val paint = MeshBuilder(1024)
        val trim = MeshBuilder(1024)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        val yellow = CinematicArtPalette.PASTEL_YELLOW
        val shade = CinematicArtPalette.HONEY_OCHRE
        val blue = CinematicArtPalette.KOLKATA_BLUE
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE
        val chrome = 0xFFE3EAF2.toInt()
        val cream = CinematicArtPalette.CREAM_PLASTER

        paint.addSoftBox(0f, 0.54f, 0f, 1.70f, 0.56f, 3.88f, yellow, bevel = 0.24f, bottomAo = 0.78f)
        paint.addSoftBox(0f, 0.84f, -1.24f, 1.50f, 0.22f, 1.22f, yellow, bevel = 0.26f)
        paint.addSoftBox(0f, 0.81f, 1.34f, 1.48f, 0.20f, 1.00f, shade, bevel = 0.24f)
        paint.addSoftBox(0f, 1.40f, 0.12f, 1.42f, 0.14f, 1.70f, yellow, bevel = 0.22f)
        paint.addSoftBox(0f, 1.48f, 0.12f, 1.20f, 0.08f, 1.40f, cream, bevel = 0.20f)

        trim.addSoftBox(0f, 0.62f, 0f, 1.73f, 0.11f, 3.80f, blue, bevel = 0.24f)
        trim.addSoftBox(0f, 1.13f, 0.10f, 1.46f, 0.44f, 1.86f, glass, bevel = 0.22f)
        trim.addBox(-0.62f, 0.68f, -2.01f, 0.18f, 0.18f, 0.06f, 0xFFFFF6DC.toInt())
        trim.addBox(0.62f, 0.68f, -2.01f, 0.18f, 0.18f, 0.06f, 0xFFFFF6DC.toInt())
        trim.addSoftBox(0f, 0.54f, -1.96f, 0.82f, 0.22f, 0.08f, chrome, bevel = 0.03f)
        trim.addSoftBox(0f, 0.34f, -2.00f, 1.72f, 0.14f, 0.14f, chrome, bevel = 0.05f)
        trim.addSoftBox(0f, 0.34f, 2.00f, 1.72f, 0.14f, 0.14f, chrome, bevel = 0.05f)
        trim.addSoftBox(0f, 1.56f, -0.18f, 0.54f, 0.14f, 0.22f, cream, bevel = 0.04f)
        trim.addBox(0f, 1.56f, -0.18f, 0.32f, 0.08f, 0.24f, 0xFFD94E48.toInt())
        addSimpleWheelPair(trim, -1.24f, 0.80f, 0.31f, 0.22f)
        addSimpleWheelPair(trim, 1.24f, 0.80f, 0.31f, 0.22f)

        brake.addBox(-0.62f, 0.68f, 1.97f, 0.20f, 0.18f, 0.06f, 0xFFE53935.toInt())
        brake.addBox(0.62f, 0.68f, 1.97f, 0.20f, 0.18f, 0.06f, 0xFFE53935.toInt())

        far.addBox(0f, 0.62f, 0f, 1.70f, 0.72f, 3.88f, yellow)
        far.addBox(0f, 1.20f, 0.1f, 1.40f, 0.52f, 1.76f, cream)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 1.25f, 2.40f, 2.6f)
    }

    private fun buildModernCar(): VehicleMeshBundle {
        val paint = MeshBuilder(1024)
        val trim = MeshBuilder(1024)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        // Built in bright neutral white so uColorTint cleanly produces silver, coral, mint, sky-blue, saffron cars
        val baseWhite = 0xFFF5F6F8.toInt()
        val darkTrim = 0xFF28303D.toInt()
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE

        paint.addSoftBox(0f, 0.52f, 0f, 1.76f, 0.54f, 4.05f, baseWhite, bevel = 0.26f, bottomAo = 0.78f)
        paint.addTaperedBox(0f, 0.78f, -1.20f, 1.64f, 1.38f, 1.48f, 1.10f, 0.16f, topOffsetZ = 0.12f, color = baseWhite)
        paint.addSoftBox(0f, 1.36f, 0.24f, 1.42f, 0.12f, 1.72f, baseWhite, bevel = 0.24f)

        trim.addTaperedBox(0f, 0.80f, 0.18f, 1.56f, 2.32f, 1.40f, 1.76f, 0.54f, topOffsetZ = 0.08f, color = glass)
        trim.addSoftBox(0f, 0.28f, 0f, 1.74f, 0.16f, 4.10f, darkTrim, bevel = 0.18f)
        trim.addBox(0f, 0.52f, -2.04f, 1.02f, 0.22f, 0.06f, darkTrim)
        trim.addBox(-0.66f, 0.64f, -2.04f, 0.26f, 0.14f, 0.06f, 0xFFFFF8E1.toInt())
        trim.addBox(0.66f, 0.64f, -2.04f, 0.26f, 0.14f, 0.06f, 0xFFFFF8E1.toInt())
        addSimpleWheelPair(trim, -1.26f, 0.83f, 0.32f, 0.22f)
        addSimpleWheelPair(trim, 1.26f, 0.83f, 0.32f, 0.22f)

        brake.addBox(-0.66f, 0.70f, 2.04f, 0.28f, 0.15f, 0.06f, 0xFFEF4444.toInt())
        brake.addBox(0.66f, 0.70f, 2.04f, 0.28f, 0.15f, 0.06f, 0xFFEF4444.toInt())

        far.addBox(0f, 0.58f, 0f, 1.76f, 0.68f, 4.05f, baseWhite)
        far.addBox(0f, 1.12f, 0.20f, 1.44f, 0.48f, 1.95f, glass)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 1.25f, 2.45f, 2.7f)
    }

    private fun buildKolkataBus(): VehicleMeshBundle {
        val paint = MeshBuilder(1200)
        val trim = MeshBuilder(1200)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        val bodyNeutral = 0xFFF2F4F8.toInt() // Tinted to WBTC Kolkata blue or terracotta/marigold
        val upperWhite = CinematicArtPalette.KOLKATA_WHITE
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE
        val roofCol = CinematicArtPalette.WARM_LIMESTONE

        paint.addSoftBox(0f, 1.04f, 0f, 2.30f, 1.28f, 8.05f, bodyNeutral, bevel = 0.26f, bottomAo = 0.78f)
        paint.addSoftBox(0f, 1.66f, 0f, 2.34f, 0.18f, 8.09f, 0xFF235280.toInt(), bevel = 0.26f)

        trim.addSoftBox(0f, 2.30f, 0f, 2.28f, 1.10f, 7.98f, upperWhite, bevel = 0.26f)
        trim.addBox(0f, 2.18f, 0.15f, 2.32f, 0.72f, 6.95f, glass)
        trim.addBox(0f, 2.16f, -4.00f, 1.96f, 0.84f, 0.10f, glass)
        trim.addBox(0f, 2.74f, -4.02f, 1.38f, 0.22f, 0.08f, CinematicArtPalette.FLOWER_MARIGOLD)
        trim.addBox(-0.78f, 0.82f, -4.04f, 0.34f, 0.22f, 0.06f, 0xFFFFF5D4.toInt())
        trim.addBox(0.78f, 0.82f, -4.04f, 0.34f, 0.22f, 0.06f, 0xFFFFF5D4.toInt())
        trim.addSoftBox(0f, 2.92f, 0f, 2.18f, 0.20f, 7.65f, roofCol, bevel = 0.26f)
        addSimpleWheelPair(trim, -2.55f, 1.08f, 0.45f, 0.30f)
        addSimpleWheelPair(trim, 2.30f, 1.08f, 0.45f, 0.30f)

        brake.addBox(-0.80f, 0.88f, 4.04f, 0.26f, 0.30f, 0.06f, 0xFFE53935.toInt())
        brake.addBox(0.80f, 0.88f, 4.04f, 0.26f, 0.30f, 0.06f, 0xFFE53935.toInt())

        far.addBox(0f, 1.04f, 0f, 2.30f, 1.32f, 8.05f, bodyNeutral)
        far.addBox(0f, 2.28f, 0f, 2.26f, 1.20f, 7.95f, upperWhite)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 1.60f, 4.55f, 4.8f)
    }

    private fun buildAutoRickshaw(): VehicleMeshBundle {
        val paint = MeshBuilder(1024)
        val trim = MeshBuilder(1024)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        val autoGreen = 0xFF2E8555.toInt()
        val autoYellow = CinematicArtPalette.PASTEL_YELLOW
        val canopyDark = 0xFF1F4D37.toInt()
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE

        paint.addSoftBox(0f, 0.48f, 0.12f, 1.22f, 0.56f, 2.20f, autoGreen, bevel = 0.22f, bottomAo = 0.78f)
        paint.addSoftBox(0f, 0.64f, -0.76f, 0.86f, 0.64f, 0.70f, autoYellow, bevel = 0.20f)
        paint.addSoftBox(0f, 1.56f, 0.18f, 1.20f, 0.32f, 2.00f, autoYellow, bevel = 0.22f)

        trim.addSoftBox(0f, 1.66f, 0.20f, 1.10f, 0.18f, 1.84f, canopyDark, bevel = 0.18f)
        trim.addBox(0f, 1.12f, -0.90f, 0.80f, 0.44f, 0.08f, glass)
        trim.addBox(0f, 0.62f, -1.14f, 0.24f, 0.20f, 0.08f, 0xFFFFF5D4.toInt())
        trim.addBox(-0.52f, 1.10f, -0.70f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        trim.addBox(0.52f, 1.10f, -0.70f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        trim.addBox(-0.52f, 1.10f, 0.96f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        trim.addBox(0.52f, 1.10f, 0.96f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        addSimpleWheelPair(trim, 0.72f, 0.58f, 0.22f, 0.16f)
        trim.addSoftBox(0f, 0.22f, -0.94f, 0.16f, 0.42f, 0.42f, 0xFF222833.toInt(), bevel = 0.06f)

        brake.addBox(-0.46f, 0.56f, 1.24f, 0.18f, 0.14f, 0.06f, 0xFFE53935.toInt())
        brake.addBox(0.46f, 0.56f, 1.24f, 0.18f, 0.14f, 0.06f, 0xFFE53935.toInt())

        far.addBox(0f, 0.56f, 0f, 1.20f, 0.68f, 2.34f, autoGreen)
        far.addBox(0f, 1.38f, 0.12f, 1.14f, 0.70f, 1.92f, autoYellow)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 0.92f, 1.62f, 2.0f)
    }

    private fun buildDeliveryVan(): VehicleMeshBundle {
        val paint = MeshBuilder(1024)
        val trim = MeshBuilder(1024)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        val cabWhite = 0xFFF4F5F7.toInt() // Tinted subtly per van variant
        val cargoCream = CinematicArtPalette.CREAM_PLASTER
        val stripeBlue = CinematicArtPalette.KOLKATA_BLUE
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE

        paint.addSoftBox(0f, 0.92f, -1.48f, 1.72f, 1.24f, 1.48f, cabWhite, bevel = 0.22f, bottomAo = 0.78f)
        paint.addSoftBox(0f, 1.32f, 0.68f, 1.82f, 1.72f, 2.95f, cargoCream, bevel = 0.18f, bottomAo = 0.80f)
        paint.addBox(0f, 1.15f, 0.68f, 1.85f, 0.22f, 2.86f, stripeBlue)

        trim.addBox(0f, 1.20f, -2.23f, 1.44f, 0.66f, 0.08f, glass)
        trim.addBox(-0.62f, 0.64f, -2.24f, 0.26f, 0.18f, 0.06f, 0xFFFFF5D4.toInt())
        trim.addBox(0.62f, 0.64f, -2.24f, 0.26f, 0.18f, 0.06f, 0xFFFFF5D4.toInt())
        trim.addSoftBox(0f, 0.36f, -2.25f, 1.72f, 0.18f, 0.14f, 0xFF2D3642.toInt(), bevel = 0.05f)
        addSimpleWheelPair(trim, -1.42f, 0.86f, 0.34f, 0.24f)
        addSimpleWheelPair(trim, 1.42f, 0.86f, 0.34f, 0.24f)

        brake.addBox(-0.68f, 0.66f, 2.18f, 0.24f, 0.20f, 0.06f, 0xFFE53935.toInt())
        brake.addBox(0.68f, 0.66f, 2.18f, 0.24f, 0.20f, 0.06f, 0xFFE53935.toInt())

        far.addBox(0f, 0.86f, -1.48f, 1.70f, 1.16f, 1.45f, cabWhite)
        far.addBox(0f, 1.32f, 0.68f, 1.80f, 1.70f, 2.95f, cargoCream)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 1.25f, 2.75f, 3.0f)
    }

    private fun buildKolkataTram(): VehicleMeshBundle {
        val paint = MeshBuilder(1400)
        val trim = MeshBuilder(1400)
        val brake = MeshBuilder(128)
        val far = MeshBuilder(256)

        val lowerNeutral = 0xFFF2F5F2.toInt() // Tinted heritage mint-green or Kolkata blue
        val upperCream = CinematicArtPalette.CREAM_PLASTER
        val gold = CinematicArtPalette.HONEY_OCHRE
        val glass = CinematicArtPalette.WINDOW_SOFT_SLATE
        val roof = CinematicArtPalette.WARM_LIMESTONE
        val steel = 0xFF424C59.toInt()

        paint.addSoftBox(0f, 1.22f, 0f, 2.26f, 1.16f, 11.0f, lowerNeutral, bevel = 0.32f, bottomAo = 0.80f)

        trim.addSoftBox(0f, 0.42f, 0f, 2.00f, 0.48f, 10.5f, 0xFF282F39.toInt(), bevel = 0.18f)
        trim.addSoftBox(0f, 1.82f, 0f, 2.30f, 0.14f, 11.06f, gold, bevel = 0.30f)
        trim.addSoftBox(0f, 2.42f, 0f, 2.24f, 1.08f, 10.8f, upperCream, bevel = 0.28f)
        trim.addBox(0f, 2.34f, 0f, 2.28f, 0.72f, 9.4f, glass)
        for (end in floatArrayOf(-1f, 1f)) {
            trim.addSoftBox(0f, 2.34f, end * 5.52f, 1.70f, 0.96f, 0.26f, glass, bevel = 0.12f)
            trim.addSoftBox(0f, 1.44f, end * 5.66f, 0.36f, 0.36f, 0.10f, 0xFFFFF4C8.toInt(), bevel = 0.04f)
            trim.addSoftBox(0f, 0.36f, end * 5.68f, 1.86f, 0.18f, 0.24f, steel, bevel = 0.08f)
        }
        trim.addSoftBox(0f, 3.04f, 0f, 2.16f, 0.26f, 10.5f, roof, bevel = 0.32f)
        trim.addSoftBox(0f, 3.24f, 0f, 1.20f, 0.22f, 8.5f, 0xFFD4CCBE.toInt(), bevel = 0.18f)
        trim.addBox(0f, 3.48f, -0.4f, 0.90f, 0.10f, 0.14f, steel)
        trim.addBox(-0.40f, 4.46f, -0.4f, 0.08f, 1.98f, 0.08f, steel)
        trim.addBox(0.40f, 4.46f, -0.4f, 0.08f, 1.98f, 0.08f, steel)
        trim.addBox(0f, 5.48f, -0.4f, 1.36f, 0.08f, 0.14f, 0xFFE3A658.toInt())

        brake.addBox(-0.78f, 1.05f, 5.62f, 0.24f, 0.20f, 0.06f, 0xFFE53935.toInt())
        brake.addBox(0.78f, 1.05f, 5.62f, 0.24f, 0.20f, 0.06f, 0xFFE53935.toInt())

        far.addBox(0f, 1.28f, 0f, 2.26f, 1.28f, 11.0f, lowerNeutral)
        far.addBox(0f, 2.50f, 0f, 2.24f, 1.16f, 10.8f, upperCream)

        return VehicleMeshBundle(paint.build(), trim.build(), brake.build(), far.build(), 1.55f, 6.0f, 6.4f)
    }

    private fun buildPedestrianShirt(): GlMesh {
        val m = MeshBuilder(256)
        // Rounded stylized torso & sleeves in neutral white so uColorTint styles each person's outfit
        m.addSoftBox(0f, 1.08f, 0f, 0.44f, 0.56f, 0.28f, 0xFFF5F6F8.toInt(), bevel = 0.08f)
        m.addSoftBox(-0.29f, 1.06f, 0f, 0.13f, 0.46f, 0.14f, 0xFFECEEF2.toInt(), bevel = 0.04f)
        m.addSoftBox(0.29f, 1.06f, 0f, 0.13f, 0.46f, 0.14f, 0xFFECEEF2.toInt(), bevel = 0.04f)
        return m.build()
    }

    private fun buildPedestrianBase(): GlMesh {
        val m = MeshBuilder(256)
        val pants = 0xFF334155.toInt()
        val skin = 0xFFC68B63.toInt()
        val hair = 0xFF231F20.toInt()
        m.addSoftBox(-0.11f, 0.40f, 0f, 0.16f, 0.78f, 0.18f, pants, bevel = 0.04f)
        m.addSoftBox(0.11f, 0.40f, 0f, 0.16f, 0.78f, 0.18f, pants, bevel = 0.04f)
        m.addFluffyPuff(0f, 1.54f, 0f, 0.18f, 0.20f, 0.18f, skin, skin, slices = 6, stacks = 2)
        m.addFluffyPuff(0f, 1.66f, 0.02f, 0.18f, 0.11f, 0.18f, hair, hair, slices = 6, stacks = 2)
        return m.build()
    }

    private fun buildPedestrianFar(): GlMesh {
        val m = MeshBuilder(64)
        m.addBox(0f, 0.85f, 0f, 0.44f, 1.65f, 0.30f, 0xFFF2F4F8.toInt())
        return m.build()
    }

    private fun buildSignalLampBox(): GlMesh {
        val m = MeshBuilder(64)
        m.addBox(0f, 0f, 0f, 1f, 1f, 1f, 0xFFFFFFFF.toInt())
        return m.build()
    }

    private fun addSimpleWheelPair(target: MeshBuilder, lz: Float, halfTrack: Float, radius: Float, width: Float) {
        val tireCol = 0xFF222833.toInt()
        val hubCol = 0xFFD8E0E8.toInt()
        for (side in floatArrayOf(-1f, 1f)) {
            val lx = side * halfTrack
            target.addSoftBox(lx, radius, lz, width, radius * 1.88f, radius * 1.88f, tireCol, bevel = radius * 0.34f, bottomAo = 0.72f)
            target.addBox(lx + side * (width * 0.42f), radius, lz, 0.04f, radius * 0.85f, radius * 0.85f, hubCol)
        }
    }
}
