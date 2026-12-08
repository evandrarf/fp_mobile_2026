import ARKit
import AVFoundation
import os
import SceneKit
import SwiftUI

struct LidarMeasureView: View {
    let onApply: (LidarMeasurementResult) -> Void

    @Environment(\.dismiss) private var dismiss

    @StateObject private var controller = LidarARController()
    @State private var cameraAuthStatus: AVAuthorizationStatus = AVCaptureDevice.authorizationStatus(for: .video)

    var body: some View {
        ZStack {
            if !LidarCapability.isARSupported {
                unsupportedStateView(
                    icon: "cube.transparent",
                    title: "Sensor LiDAR / ARKit Tidak Tersedia",
                    message: "Pengukuran dimensi 3D membutuhkan perangkat fisik iPhone/iPad yang mendukung ARKit (dan LiDAR Scanner pada model Pro untuk peta kedalaman).",
                    showSettingsButton: false
                )
            } else if cameraAuthStatus == .denied || cameraAuthStatus == .restricted {
                unsupportedStateView(
                    icon: "camera.fill",
                    title: "Izin Kamera Dibutuhkan",
                    message: "BerbagiBarang membutuhkan akses kamera untuk menjalankan pemindai dimensi LiDAR / AR. Aktifkan izin kamera di Pengaturan iOS.",
                    showSettingsButton: true
                )
            } else if cameraAuthStatus == .authorized {
                LidarARSceneContainer(controller: controller)
                    .ignoresSafeArea()

                // Reticle bidikan tepat di tengah layar penuh (selaras dengan sumbu optik LiDAR & bounds.midY)
                ZStack {
                    Circle()
                        .stroke(controller.hasSurfaceLock ? AppColors.brandGreen : Color.white.opacity(0.8), lineWidth: 2.2)
                        .frame(width: 26, height: 26)
                    Circle()
                        .fill(controller.hasSurfaceLock ? AppColors.brandGreen : Color.white)
                        .frame(width: 5, height: 5)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .ignoresSafeArea()
                .allowsHitTesting(false)
            } else {
                Color.black.ignoresSafeArea()
                ProgressView("Meminta izin kamera...")
                    .tint(.white)
                    .foregroundStyle(.white)
            }

            // Overlay HUD atas & bawah
            VStack(spacing: 0) {
                topHudBar
                Spacer()
                if LidarCapability.isARSupported && cameraAuthStatus == .authorized {
                    bottomControlPanel
                }
            }
        }
        .task {
            await ensureCameraPermission()
        }
        .onDisappear {
            controller.pauseSession()
        }
    }

    private func ensureCameraPermission() async {
        let current = AVCaptureDevice.authorizationStatus(for: .video)
        cameraAuthStatus = current
        if current == .notDetermined {
            let granted = await AVCaptureDevice.requestAccess(for: .video)
            cameraAuthStatus = granted ? .authorized : .denied
        }
    }

    private func unsupportedStateView(
        icon: String,
        title: String,
        message: String,
        showSettingsButton: Bool
    ) -> some View {
        ZStack {
            AppColors.canvas.ignoresSafeArea()
            VStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.system(size: 44))
                    .foregroundStyle(AppColors.mutedInk)
                Text(title)
                    .font(AppFont.titleBold(17))
                    .foregroundStyle(AppColors.ink)
                    .multilineTextAlignment(.center)
                Text(message)
                    .font(AppFont.body(14))
                    .foregroundStyle(AppColors.mutedInk)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 28)

                if showSettingsButton {
                    Button {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    } label: {
                        Text("Buka Pengaturan")
                            .font(AppFont.titleBold(14))
                            .foregroundStyle(AppColors.onPrimaryButton)
                            .padding(.horizontal, 22)
                            .frame(height: 46)
                            .background(AppColors.primaryButton, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 4)
                }
            }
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
                            .foregroundStyle(.white.opacity(0.92))
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(.black.opacity(0.6), in: Capsule())

                Spacer()

                HStack(spacing: 8) {
                    Button {
                        controller.undoLastMark()
                    } label: {
                        Image(systemName: "arrow.uturn.backward")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(.black.opacity(0.55), in: Circle())
                    }
                    .disabled(!controller.hasAnyMark)
                    .opacity(controller.hasAnyMark ? 1 : 0.4)
                    .buttonStyle(.plain)

                    Button {
                        controller.resetAll()
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(.black.opacity(0.55), in: Circle())
                    }
                    .disabled(!controller.hasAnyMark)
                    .opacity(controller.hasAnyMark ? 1 : 0.4)
                    .buttonStyle(.plain)
                }
            }

            if let sessionErr = controller.sessionErrorMessage {
                Text(sessionErr)
                    .font(AppFont.caption(12))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(AppColors.alertRed.opacity(0.9), in: Capsule())
            } else if let liveCm = controller.liveSegmentCm {
                Text(String(format: "%@: %.1f cm", controller.currentAxisLabel, liveCm))
                    .font(AppFont.display(20))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(AppColors.brandGreen.opacity(0.92), in: Capsule())
                    .shadow(color: .black.opacity(0.25), radius: 8, y: 3)
            } else if LidarCapability.isARSupported && cameraAuthStatus == .authorized {
                Text(controller.instructionText)
                    .font(AppFont.caption(12))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .background(.black.opacity(0.58), in: Capsule())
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
    @Published var trackingWarning: String?
    @Published var sessionErrorMessage: String?

    weak var sceneView: ARSCNView?
    private var isSessionConfigured = false

    // Simpan node per langkah untuk mendukung Undo presisi
    private var pendingStartNode: SCNNode?
    private var completedSegments: [[SCNNode]] = []
    private var previewLineNode: SCNNode?
    private var currentAimPoint: SIMD3<Float>?

    // Throttle ARFrame delegate ke ~16 Hz agar MainActor & SwiftUI tetap halus dan ARFrame tidak pernah tertahan
    private let frameThrottleLock = OSAllocatedUnfairLock(initialState: TimeInterval(0))
    private nonisolated static let minFrameInterval: TimeInterval = 0.06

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
        if let trackingWarning, !hasSurfaceLock {
            return trackingWarning
        }
        if !hasSurfaceLock {
            return "Arahkan kamera ke objek (jarak 15 cm – 4 m) agar titik LiDAR/AR terkunci..."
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
        guard !isSessionConfigured else { return }
        isSessionConfigured = true
        startSession()
    }

    func startSession() {
        guard let sceneView else { return }
        if sessionErrorMessage != nil {
            sessionErrorMessage = nil
        }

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
        sceneView?.session.delegate = nil
        isSessionConfigured = false
    }

    func placeMarkAtCenter() {
        guard let point = currentAimPoint, nextAxisIndex < 3 else { return }
        let generator = UIImpactFeedbackGenerator(style: .medium)
        generator.impactOccurred()

        if let start = pendingStartPoint {
            let meters = simd_distance(start, point)
            let cm = Double(meters) * 100.0
            let endNode = addSphereNode(at: point)
            let lineNode = addLineNode(from: start, to: point)
            var segmentNodes: [SCNNode] = []
            if let startNode = pendingStartNode { segmentNodes.append(startNode) }
            if let endNode { segmentNodes.append(endNode) }
            if let lineNode { segmentNodes.append(lineNode) }
            completedSegments.append(segmentNodes)

            pendingStartNode = nil
            pendingStartPoint = nil
            liveSegmentCm = nil
            hidePreviewLine()

            switch nextAxisIndex {
            case 0: lengthCm = cm
            case 1: widthCm = cm
            case 2: heightCm = cm
            default: break
            }
        } else {
            pendingStartPoint = point
            pendingStartNode = addSphereNode(at: point)
        }
    }

    func undoLastMark() {
        if pendingStartPoint != nil {
            pendingStartNode?.removeFromParentNode()
            pendingStartNode = nil
            pendingStartPoint = nil
            liveSegmentCm = nil
            hidePreviewLine()
            return
        }

        if let lastNodes = completedSegments.popLast() {
            lastNodes.forEach { $0.removeFromParentNode() }
        }

        if heightCm != nil {
            heightCm = nil
        } else if widthCm != nil {
            widthCm = nil
        } else if lengthCm != nil {
            lengthCm = nil
        }
    }

    func resetAll() {
        pendingStartNode?.removeFromParentNode()
        pendingStartNode = nil
        completedSegments.flatMap { $0 }.forEach { $0.removeFromParentNode() }
        completedSegments.removeAll()
        hidePreviewLine()
        pendingStartPoint = nil
        liveSegmentCm = nil
        lengthCm = nil
        widthCm = nil
        heightCm = nil
    }

    // MARK: - ARSessionDelegate

    nonisolated func session(_ session: ARSession, didUpdate frame: ARFrame) {
        let now = frame.timestamp
        let shouldProcess = frameThrottleLock.withLock { lastTime -> Bool in
            if now - lastTime < Self.minFrameInterval {
                return false
            }
            lastTime = now
            return true
        }
        guard shouldProcess else { return }

        // Ekstrak seluruh data dari ARFrame secara sinkron agar ARFrame langsung dilepas
        let snapshot = LidarCapability.extractSnapshot(from: frame)

        Task { @MainActor [weak self] in
            guard let self, let view = self.sceneView else { return }
            self.trackingWarning = snapshot.trackingIssueMessage
            self.liveCenterDepthMeters = snapshot.centerDepthMeters

            // Prioritas 1: Proyeksi langsung dari peta kedalaman LiDAR (akurat pada benda melengkung/kecil/vertikal)
            // Prioritas 2: Fallback AR raycast untuk iPhone tanpa LiDAR atau saat di luar jangkauan LiDAR
            let hitPoint = snapshot.lidarWorldPoint ?? self.raycastCenterWorldPosition(in: view)
            self.currentAimPoint = hitPoint
            self.hasSurfaceLock = hitPoint != nil

            if let start = self.pendingStartPoint, let end = hitPoint {
                let cm = Double(simd_distance(start, end)) * 100.0
                self.liveSegmentCm = cm
                self.updatePreviewLine(from: start, to: end)
            } else {
                self.liveSegmentCm = nil
                self.hidePreviewLine()
            }
        }
    }

    nonisolated func session(_ session: ARSession, didFailWithError error: Error) {
        let message = error.localizedDescription
        Task { @MainActor [weak self] in
            self?.sessionErrorMessage = "Sesi AR/LiDAR gagal: \(message)"
        }
    }

    nonisolated func sessionWasInterrupted(_ session: ARSession) {
        Task { @MainActor [weak self] in
            self?.trackingWarning = "Sesi kamera AR dijeda sementara..."
            self?.hasSurfaceLock = false
        }
    }

    nonisolated func sessionInterruptionEnded(_ session: ARSession) {
        Task { @MainActor [weak self] in
            self?.trackingWarning = nil
            self?.startSession()
        }
    }

    // MARK: - Raycast & Reusable 3D Nodes

    private func raycastCenterWorldPosition(in view: ARSCNView) -> SIMD3<Float>? {
        let bounds = view.bounds
        guard bounds.width > 0, bounds.height > 0 else { return nil }
        let center = CGPoint(x: bounds.midX, y: bounds.midY)
        let targets: [ARRaycastQuery.Target] = [.existingPlaneGeometry, .estimatedPlane, .existingPlaneInfinite]
        for target in targets {
            if let query = view.raycastQuery(from: center, allowing: target, alignment: .any),
               let result = view.session.raycast(query).first {
                let col = result.worldTransform.columns.3
                let pt = SIMD3<Float>(col.x, col.y, col.z)
                if pt.x.isFinite && pt.y.isFinite && pt.z.isFinite {
                    return pt
                }
            }
        }
        return nil
    }

    @discardableResult
    private func addSphereNode(at position: SIMD3<Float>) -> SCNNode? {
        guard let sceneView else { return nil }
        let sphere = SCNSphere(radius: 0.008)
        let mat = SCNMaterial()
        mat.diffuse.contents = UIColor(red: 36 / 255, green: 168 / 255, blue: 65 / 255, alpha: 1)
        mat.lightingModel = .constant
        mat.readsFromDepthBuffer = false
        sphere.materials = [mat]

        let node = SCNNode(geometry: sphere)
        node.renderingOrder = 20
        node.simdPosition = position
        sceneView.scene.rootNode.addChildNode(node)
        return node
    }

    @discardableResult
    private func addLineNode(from start: SIMD3<Float>, to end: SIMD3<Float>) -> SCNNode? {
        guard let sceneView else { return nil }
        let node = makeUnitCylinderNode(color: UIColor(red: 36 / 255, green: 168 / 255, blue: 65 / 255, alpha: 1))
        positionCylinderNode(node, from: start, to: end)
        sceneView.scene.rootNode.addChildNode(node)
        return node
    }

    private func updatePreviewLine(from start: SIMD3<Float>, to end: SIMD3<Float>) {
        guard let sceneView else { return }
        let node: SCNNode
        if let existing = previewLineNode {
            node = existing
        } else {
            let created = makeUnitCylinderNode(color: UIColor.white.withAlphaComponent(0.9))
            sceneView.scene.rootNode.addChildNode(created)
            previewLineNode = created
            node = created
        }

        SCNTransaction.begin()
        SCNTransaction.disableActions = true
        node.isHidden = false
        positionCylinderNode(node, from: start, to: end)
        SCNTransaction.commit()
    }

    private func hidePreviewLine() {
        previewLineNode?.isHidden = true
    }

    private func makeUnitCylinderNode(color: UIColor) -> SCNNode {
        let cylinder = SCNCylinder(radius: 0.0025, height: 1.0)
        let mat = SCNMaterial()
        mat.diffuse.contents = color
        mat.lightingModel = .constant
        mat.readsFromDepthBuffer = false
        cylinder.materials = [mat]

        let node = SCNNode(geometry: cylinder)
        node.renderingOrder = 15
        return node
    }

    private func positionCylinderNode(_ node: SCNNode, from start: SIMD3<Float>, to end: SIMD3<Float>) {
        let vector = end - start
        let distance = simd_length(vector)
        node.simdPosition = (start + end) * 0.5
        node.simdScale = SIMD3<Float>(1, max(distance, 0.001), 1)

        if distance > 0.0001 {
            let up = SIMD3<Float>(0, 1, 0)
            let dir = simd_normalize(vector)
            let dot = simd_dot(up, dir)
            if dot < -0.9999 {
                node.simdOrientation = simd_quatf(angle: .pi, axis: SIMD3<Float>(1, 0, 0))
            } else if dot < 0.9999 {
                node.simdOrientation = simd_quatf(from: up, to: dir)
            } else {
                node.simdOrientation = simd_quatf(ix: 0, iy: 0, iz: 0, r: 1)
            }
        }
    }
}

private struct LidarARSceneContainer: UIViewRepresentable {
    let controller: LidarARController

    func makeUIView(context: Context) -> ARSCNView {
        let view = ARSCNView(frame: .zero)
        view.automaticallyUpdatesLighting = true
        view.showsStatistics = false
        DispatchQueue.main.async {
            controller.attach(sceneView: view)
        }
        return view
    }

    func updateUIView(_ uiView: ARSCNView, context: Context) {}
}
