import ARKit
import Foundation

struct LidarMeasurementResult: Equatable, Sendable {
    let lengthCm: Double?
    let widthCm: Double?
    let heightCm: Double?
    let usedHardwareLidar: Bool

    var hasAnyValue: Bool {
        lengthCm != nil || widthCm != nil || heightCm != nil
    }

    var formattedDimensions: String {
        let vals: [(String, Double)] = [
            ("P", lengthCm),
            ("L", widthCm),
            ("T", heightCm)
        ].compactMap { label, v in
            guard let v else { return nil }
            return (label, v)
        }
        guard !vals.isEmpty else { return "" }
        if vals.count == 1 {
            return String(format: "%.0f cm", vals[0].1.rounded())
        }
        let numbers = vals.map { String(format: "%.0f", $0.1.rounded()) }.joined(separator: " × ")
        let labels = vals.map(\.0).joined(separator: "×")
        return "\(numbers) cm (\(labels))"
    }

    var descriptionLine: String {
        guard hasAnyValue else { return "" }
        let tag = usedHardwareLidar ? "LiDAR" : "AR"
        return "Perkiraan dimensi (\(tag)): \(formattedDimensions)"
    }
}

/// Snapshot ringan yang diekstrak secara sinkron dari `ARFrame` agar `ARFrame` tidak pernah
/// tertahan di dalam `Task` async (mencegah ARKit kamera membeku / frame drop).
struct LidarFrameSnapshot: Sendable {
    let centerDepthMeters: Float?
    let lidarWorldPoint: SIMD3<Float>?
    let trackingIssueMessage: String?
}

/// Mendeteksi kapabilitas hardware Apple LiDAR Scanner (Scene Depth & Mesh Reconstruction) via ARKit
/// dan memproyeksikan titik kedalaman LiDAR langsung ke koordinat dunia 3D.
enum LidarCapability {
    static var isARSupported: Bool {
        ARWorldTrackingConfiguration.isSupported
    }

    static var hasHardwareLidar: Bool {
        guard ARWorldTrackingConfiguration.isSupported else { return false }
        return ARWorldTrackingConfiguration.supportsSceneReconstruction(.mesh) ||
            ARWorldTrackingConfiguration.supportsFrameSemantics(.sceneDepth) ||
            ARWorldTrackingConfiguration.supportsFrameSemantics(.smoothedSceneDepth)
    }

    static var statusBadgeTitle: String {
        if hasHardwareLidar { return "LiDAR Aktif" }
        if isARSupported { return "Mode AR Standar" }
        return "AR Tidak Didukung"
    }

    /// Mengekstrak kedalaman tengah (median 3x3 + filter confidence) dan posisi 3D dunia
    /// secara sinkron dari `ARFrame` tanpa menahan referensi `ARFrame`.
    static func extractSnapshot(from frame: ARFrame) -> LidarFrameSnapshot {
        let trackingIssue = trackingWarningMessage(for: frame.camera.trackingState)
        let depth = centerDepthMeters(from: frame)
        let worldPoint: SIMD3<Float>?
        if let depth {
            // Di sistem koordinat kamera ARKit, sumbu optik tengah selalu mengarah ke -Z.
            let cameraSpacePoint = SIMD4<Float>(0, 0, -depth, 1)
            let world4 = frame.camera.transform * cameraSpacePoint
            let pt = SIMD3<Float>(world4.x, world4.y, world4.z)
            if pt.x.isFinite && pt.y.isFinite && pt.z.isFinite {
                worldPoint = pt
            } else {
                worldPoint = nil
            }
        } else {
            worldPoint = nil
        }
        return LidarFrameSnapshot(
            centerDepthMeters: depth,
            lidarWorldPoint: worldPoint,
            trackingIssueMessage: trackingIssue
        )
    }

    /// Membaca median jarak 3x3 (meter) di pusat peta kedalaman LiDAR (`ARFrame.smoothedSceneDepth` / `sceneDepth`)
    /// dengan validasi `confidenceMap` agar pengukuran stabil dan tidak melompat.
    static func centerDepthMeters(from frame: ARFrame) -> Float? {
        guard let sceneDepth = frame.smoothedSceneDepth ?? frame.sceneDepth else {
            return nil
        }
        let depthMap = sceneDepth.depthMap
        let confidenceMap = sceneDepth.confidenceMap

        CVPixelBufferLockBaseAddress(depthMap, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(depthMap, .readOnly) }

        if let confidenceMap {
            CVPixelBufferLockBaseAddress(confidenceMap, .readOnly)
        }
        defer {
            if let confidenceMap {
                CVPixelBufferUnlockBaseAddress(confidenceMap, .readOnly)
            }
        }

        let width = CVPixelBufferGetWidth(depthMap)
        let height = CVPixelBufferGetHeight(depthMap)
        guard width >= 3, height >= 3,
              let depthBase = CVPixelBufferGetBaseAddress(depthMap) else {
            return nil
        }

        let depthRowStride = CVPixelBufferGetBytesPerRow(depthMap) / MemoryLayout<Float32>.stride
        let depthBuffer = depthBase.assumingMemoryBound(to: Float32.self)

        let confBuffer: UnsafePointer<UInt8>?
        let confRowStride: Int
        if let confidenceMap,
           CVPixelBufferGetWidth(confidenceMap) == width,
           CVPixelBufferGetHeight(confidenceMap) == height,
           let confBase = CVPixelBufferGetBaseAddress(confidenceMap) {
            confBuffer = UnsafePointer(confBase.assumingMemoryBound(to: UInt8.self))
            confRowStride = CVPixelBufferGetBytesPerRow(confidenceMap)
        } else {
            confBuffer = nil
            confRowStride = 0
        }

        let cx = width / 2
        let cy = height / 2
        var highConfSamples: [Float] = []
        var fallbackSamples: [Float] = []
        highConfSamples.reserveCapacity(9)
        fallbackSamples.reserveCapacity(9)

        for dy in -1...1 {
            for dx in -1...1 {
                let x = cx + dx
                let y = cy + dy
                let d = depthBuffer[y * depthRowStride + x]
                guard d.isFinite, d >= 0.08, d <= 5.0 else { continue }
                fallbackSamples.append(d)

                if let confBuffer {
                    // ARConfidenceLevel: 0 = low, 1 = medium, 2 = high
                    let conf = confBuffer[y * confRowStride + x]
                    if conf >= 1 {
                        highConfSamples.append(d)
                    }
                } else {
                    highConfSamples.append(d)
                }
            }
        }

        let chosen = highConfSamples.isEmpty ? fallbackSamples : highConfSamples
        guard !chosen.isEmpty else { return nil }
        let sorted = chosen.sorted()
        return sorted[sorted.count / 2]
    }

    private static func trackingWarningMessage(for state: ARCamera.TrackingState) -> String? {
        switch state {
        case .normal:
            return nil
        case .notAvailable:
            return "Menyiapkan kamera AR..."
        case .limited(let reason):
            switch reason {
            case .initializing:
                return "Menginisialisasi sensor LiDAR / AR..."
            case .excessiveMotion:
                return "Gerakkan iPhone lebih perlahan."
            case .insufficientFeatures:
                return "Pencahayaan kurang atau permukaan terlalu polos."
            case .relocalizing:
                return "Menyelaraskan ulang posisi kamera..."
            @unknown default:
                return "Menstabilkan pelacakan AR..."
            }
        }
    }
}
