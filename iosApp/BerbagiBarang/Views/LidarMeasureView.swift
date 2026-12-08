import ARKit
import SceneKit
import SwiftUI

struct LidarMeasureView: View {
    let onApply: (LidarMeasurementResult) -> Void

    @Environment(\.dismiss) private var dismiss

    @StateObject private var controller = LidarARController()

    var body: some View {
        ZStack {
            if LidarCapability.isARSupported {
                LidarARSceneContainer(controller: controller)
                    .ignoresSafeArea()

                // Reticle bidikan di tengah layar
                ZStack {
                    Circle()
                        .stroke(controller.hasSurfaceLock ? AppColors.brandGreen : Color.white.opacity(0.75), lineWidth: 2)
                        .frame(width: 24, height: 24)
                    Circle()
                        .fill(controller.hasSurfaceLock ? AppColors.brandGreen : Color.white)
                        .frame(width: 5, height: 5)
                }
                .allowsHitTesting(false)
            } else {
                AppColors.canvas.ignoresSafeArea()
                VStack(spacing: 12) {
                    Image(systemName: "cube.transparent")
                        .font(.system(size: 44))
                        .foregroundStyle(AppColors.mutedInk)
                    Text("Sensor LiDAR / ARKit Tidak Tersedia")
                        .font(AppFont.titleBold(17))
                        .foregroundStyle(AppColors.ink)
                    Text("Pengukuran dimensi 3D membutuhkan perangkat fisik iPhone/iPad yang mendukung ARKit (dan LiDAR Scanner pada model Pro untuk akurasi peta kedalaman).")
                        .font(AppFont.body(14))
                        .foregroundStyle(AppColors.mutedInk)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                }
            }

            // Overlay HUD atas & bawah
            VStack(spacing: 0) {
                topHudBar
                Spacer()
                if LidarCapability.isARSupported {
                    bottomControlPanel
                }
            }
        }
        .onDisappear {
            controller.pauseSession()
        }
    }

    private var topHudBar: some View {
        VStack(spacing: 8) {
            HStack {
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(.black.opacity(0.55), in: Circle())
                }
                .buttonStyle(.plain)

                Spacer()

                // Status badge LiDAR + Live Depth readout
                HStack(spacing: 6) {
                    Circle()
                        .fill(LidarCapability.hasHardwareLidar ? AppColors.brandGreen : AppColors.pendingAmber)
                        .frame(width: 8, height: 8)
                    Text(LidarCapability.statusBadgeTitle)
                        .font(AppFont.labelBold(12))
                        .foregroundStyle(.white)
                    if let depth = controller.liveCenterDepthMeters {
                        Text(String(format: "· %.2f m", depth))
                            .font(AppFont.label(12))
                            .foregroundStyle(.white.opacity(0.9))
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(.black.opacity(0.6), in: Capsule())

                Spacer()

                Button {
                    controller.resetAll()
                } label: {
                    Image(systemName: "arrow.counterclockwise")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(.black.opacity(0.55), in: Circle())
                }
                .disabled(!controller.hasAnyMark)
                .opacity(controller.hasAnyMark ? 1 : 0.45)
                .buttonStyle(.plain)
            }

            // Live readout jarak saat sedang menarik garis antara titik 1 -> titik 2
            if let liveCm = controller.liveSegmentCm {
                Text(String(format: "%@: %.1f cm", controller.currentAxisLabel, liveCm))
                    .font(AppFont.display(20))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(AppColors.brandGreen.opacity(0.92), in: Capsule())
                    .shadow(color: .black.opacity(0.25), radius: 8, y: 3)
            } else if LidarCapability.isARSupported {
                Text(controller.instructionText)
                    .font(AppFont.caption(12))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .background(.black.opacity(0.55), in: Capsule())
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 12)
    }

    private var bottomControlPanel: some View {
        VStack(spacing: 12) {
            // Ringkasan 3 dimensi: Panjang, Lebar, Tinggi
            HStack(spacing: 8) {
                dimensionChip(title: "Panjang", value: controller.lengthCm, active: controller.nextAxisIndex == 0)
                dimensionChip(title: "Lebar", value: controller.widthCm, active: controller.nextAxisIndex == 1)
                dimensionChip(title: "Tinggi", value: controller.heightCm, active: controller.nextAxisIndex == 2)
            }

            HStack(spacing: 10) {
                if controller.nextAxisIndex < 3 {
                    Button {
                        controller.placeMarkAtCenter()
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: controller.pendingStartPoint == nil ? "plus.circle.fill" : "checkmark.circle.fill")
                                .font(.system(size: 18, weight: .semibold))
                            Text(controller.pendingStartPoint == nil
                                 ? "Tandai Awal \(controller.currentAxisLabel)"
                                 : "Tandai Akhir \(controller.currentAxisLabel)")
                                .font(AppFont.titleBold(14))
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(
                            controller.hasSurfaceLock ? AppColors.brandGreen : Color.gray.opacity(0.65),
                            in: Capsule()
                        )
                    }
                    .disabled(!controller.hasSurfaceLock)
                    .buttonStyle(.plain)
                }

                if controller.result.hasAnyValue {
                    Button {
                        onApply(controller.result)
                        dismiss()
                    } label: {
                        Text("Pakai Hasil")
                            .font(AppFont.titleBold(14))
                            .foregroundStyle(.black)
                            .padding(.horizontal, 20)
                            .frame(height: 52)
                            .background(Color.white, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(16)
        .background(.black.opacity(0.68), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.bottom, 22)
    }

    private func dimensionChip(title: String, value: Double?, active: Bool) -> some View {
        VStack(spacing: 3) {
            Text(title)
                .font(AppFont.caption(11))
                .foregroundStyle(.white.opacity(0.75))
            Text(value.map { String(format: "%.0f cm", $0.rounded()) } ?? "—")
                .font(AppFont.titleBold(14))
                .foregroundStyle(value != nil ? AppColors.brandGreen : .white)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(
            active ? Color.white.opacity(0.18) : Color.white.opacity(0.08),
            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(active ? AppColors.brandGreen : Color.clear, lineWidth: 1.5)
        )
    }
}

// MARK: - ARKit + LiDAR Scene Controller

@MainActor
final class LidarARController: NSObject, ObservableObject, ARSessionDelegate {
    @Published var liveCenterDepthMeters: Float?
    @Published var hasSurfaceLock: Bool = false
    @Published var pendingStartPoint: SIMD3<Float>?
    @Published var liveSegmentCm: Double?
    @Published var lengthCm: Double?
    @Published var widthCm: Double?
    @Published var heightCm: Double?

    weak var sceneView: ARSCNView?
    private var placedNodes: [SCNNode] = []
    private var previewLineNode: SCNNode?
    private var currentAimPoint: SIMD3<Float>?

    var nextAxisIndex: Int {
        if lengthCm == nil { return 0 }
        if widthCm == nil { return 1 }
        if heightCm == nil { return 2 }
        return 3
    }

    var currentAxisLabel: String {
        switch nextAxisIndex {
        case 0: return "Panjang"
        case 1: return "Lebar"
        case 2: return "Tinggi"
        default: return "Selesai"
        }
    }

    var hasAnyMark: Bool {
        pendingStartPoint != nil || lengthCm != nil || widthCm != nil || heightCm != nil
    }

    var result: LidarMeasurementResult {
        LidarMeasurementResult(
            lengthCm: lengthCm,
            widthCm: widthCm,
            heightCm: heightCm,
            usedHardwareLidar: LidarCapability.hasHardwareLidar
        )
    }

    var instructionText: String {
        if !hasSurfaceLock {
            return "Arahkan kamera perlahan ke barang agar permukaan terdeteksi..."
        }
        if nextAxisIndex >= 3 {
            return "3 dimensi terukur! Ketuk \"Pakai Hasil\" untuk memasukkan ke deskripsi."
        }
        if pendingStartPoint == nil {
            return "Bidik ujung awal \(currentAxisLabel.lowercased()) barang lalu ketuk Tandai."
        }
        return "Geser ke ujung akhir \(currentAxisLabel.lowercased()) lalu ketuk Tandai."
    }

    func attach(sceneView: ARSCNView) {
        self.sceneView = sceneView
        sceneView.session.delegate = self

        let config = ARWorldTrackingConfiguration()
        config.planeDetection = [.horizontal, .vertical]
        config.environmentTexturing = .automatic

        // Aktifkan LiDAR Mesh Reconstruction & Scene Depth jika tersedia di perangkat
        if ARWorldTrackingConfiguration.supportsSceneReconstruction(.mesh) {
            config.sceneReconstruction = .mesh
        }
        if ARWorldTrackingConfiguration.supportsFrameSemantics(.smoothedSceneDepth) {
            config.frameSemantics.insert(.smoothedSceneDepth)
        } else if ARWorldTrackingConfiguration.supportsFrameSemantics(.sceneDepth) {
            config.frameSemantics.insert(.sceneDepth)
        }

        sceneView.session.run(config, options: [.resetTracking, .removeExistingAnchors])
    }

    func pauseSession() {
        sceneView?.session.pause()
    }

    func placeMarkAtCenter() {
        guard let point = currentAimPoint, nextAxisIndex < 3 else { return }
        let generator = UIImpactFeedbackGenerator(style: .medium)
        generator.impactOccurred()

        if let start = pendingStartPoint {
            let meters = simd_distance(start, point)
            let cm = Double(meters) * 100.0
            addSphereNode(at: point)
            addLineNode(from: start, to: point)
            clearPreviewLine()
            pendingStartPoint = nil
            liveSegmentCm = nil

            switch nextAxisIndex {
            case 0: lengthCm = cm
            case 1: widthCm = cm
            case 2: heightCm = cm
            default: break
            }
        } else {
            pendingStartPoint = point
            addSphereNode(at: point)
        }
    }

    func resetAll() {
        placedNodes.forEach { $0.removeFromParentNode() }
        placedNodes.removeAll()
        clearPreviewLine()
        pendingStartPoint = nil
        liveSegmentCm = nil
        lengthCm = nil
        widthCm = nil
        heightCm = nil
    }

    // MARK: - ARSessionDelegate

    nonisolated func session(_ session: ARSession, didUpdate frame: ARFrame) {
        let depth = LidarCapability.centerDepthMeters(from: frame)
        Task { @MainActor [weak self] in
            guard let self, let view = self.sceneView else { return }
            self.liveCenterDepthMeters = depth
            let hitPoint = self.raycastCenterWorldPosition(in: view)
            self.currentAimPoint = hitPoint
            self.hasSurfaceLock = hitPoint != nil

            if let start = self.pendingStartPoint, let end = hitPoint {
                let cm = Double(simd_distance(start, end)) * 100.0
                self.liveSegmentCm = cm
                self.updatePreviewLine(from: start, to: end)
            } else {
                self.liveSegmentCm = nil
                self.clearPreviewLine()
            }
        }
    }

    // MARK: - Raycast & 3D Nodes

    private func raycastCenterWorldPosition(in view: ARSCNView) -> SIMD3<Float>? {
        let center = CGPoint(x: view.bounds.midX, y: view.bounds.midY)
        let targets: [ARRaycastQuery.Target] = [.existingPlaneGeometry, .estimatedPlane]
        for target in targets {
            if let query = view.raycastQuery(from: center, allowing: target, alignment: .any),
               let result = view.session.raycast(query).first {
                let col = result.worldTransform.columns.3
                return SIMD3<Float>(col.x, col.y, col.z)
            }
        }
        return nil
    }

    private func addSphereNode(at position: SIMD3<Float>) {
        guard let sceneView else { return }
        let sphere = SCNSphere(radius: 0.008)
        let mat = SCNMaterial()
        mat.diffuse.contents = UIColor(red: 36 / 255, green: 168 / 255, blue: 65 / 255, alpha: 1)
        mat.lightingModel = .constant
        sphere.materials = [mat]

        let node = SCNNode(geometry: sphere)
        node.simdPosition = position
        sceneView.scene.rootNode.addChildNode(node)
        placedNodes.append(node)
    }

    private func addLineNode(from start: SIMD3<Float>, to end: SIMD3<Float>) {
        guard let sceneView else { return }
        let node = makeLineNode(from: start, to: end, color: UIColor(red: 36 / 255, green: 168 / 255, blue: 65 / 255, alpha: 1))
        sceneView.scene.rootNode.addChildNode(node)
        placedNodes.append(node)
    }

    private func updatePreviewLine(from start: SIMD3<Float>, to end: SIMD3<Float>) {
        clearPreviewLine()
        guard let sceneView else { return }
        let node = makeLineNode(from: start, to: end, color: UIColor.white.withAlphaComponent(0.85))
        sceneView.scene.rootNode.addChildNode(node)
        previewLineNode = node
    }

    private func clearPreviewLine() {
        previewLineNode?.removeFromParentNode()
        previewLineNode = nil
    }

    private func makeLineNode(from start: SIMD3<Float>, to end: SIMD3<Float>, color: UIColor) -> SCNNode {
        let vector = end - start
        let distance = simd_length(vector)
        let cylinder = SCNCylinder(radius: 0.0025, height: CGFloat(max(distance, 0.001)))
        let mat = SCNMaterial()
        mat.diffuse.contents = color
        mat.lightingModel = .constant
        cylinder.materials = [mat]

        let node = SCNNode(geometry: cylinder)
        node.simdPosition = (start + end) * 0.5

        if distance > 0.0001 {
            let up = SIMD3<Float>(0, 1, 0)
            let dir = simd_normalize(vector)
            let dot = simd_dot(up, dir)
            if dot < -0.9999 {
                node.simdOrientation = simd_quatf(angle: .pi, axis: SIMD3<Float>(1, 0, 0))
            } else if dot < 0.9999 {
                node.simdOrientation = simd_quatf(from: up, to: dir)
            }
        }
        return node
    }
}

private struct LidarARSceneContainer: UIViewRepresentable {
    let controller: LidarARController

    func makeUIView(context: Context) -> ARSCNView {
        let view = ARSCNView(frame: .zero)
        view.automaticallyUpdatesLighting = true
        view.showsStatistics = false
        controller.attach(sceneView: view)
        return view
    }

    func updateUIView(_ uiView: ARSCNView, context: Context) {}
}
