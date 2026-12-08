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

/// Mendeteksi kapabilitas hardware Apple LiDAR Scanner (Scene Depth & Mesh Reconstruction) via ARKit.
enum LidarCapability {
    static var isARSupported: Bool {
        ARWorldTrackingConfiguration.isSupported
    }

    static var hasHardwareLidar: Bool {
        guard ARWorldTrackingConfiguration.isSupported else { return false }
        return ARWorldTrackingConfiguration.supportsSceneReconstruction(.mesh) ||
            ARWorldTrackingConfiguration.supportsFrameSemantics(.sceneDepth)
    }

    static var statusBadgeTitle: String {
        if hasHardwareLidar { return "LiDAR Aktif" }
        if isARSupported { return "Mode AR Standar" }
        return "AR Tidak Didukung"
    }

    /// Membaca jarak (meter) pada piksel tengah dari peta kedalaman LiDAR (`ARFrame.sceneDepth`).
    static func centerDepthMeters(from frame: ARFrame) -> Float? {
        guard let depthMap = frame.smoothedSceneDepth?.depthMap ?? frame.sceneDepth?.depthMap else {
            return nil
        }
        CVPixelBufferLockBaseAddress(depthMap, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(depthMap, .readOnly) }

        let width = CVPixelBufferGetWidth(depthMap)
        let height = CVPixelBufferGetHeight(depthMap)
        guard width > 0, height > 0, let baseAddress = CVPixelBufferGetBaseAddress(depthMap) else {
            return nil
        }

        let bytesPerRow = CVPixelBufferGetBytesPerRow(depthMap)
        let rowStride = bytesPerRow / MemoryLayout<Float32>.stride
        let buffer = baseAddress.assumingMemoryBound(to: Float32.self)
        let depth = buffer[(height / 2) * rowStride + (width / 2)]

        guard depth.isFinite, depth > 0.05, depth < 8.0 else { return nil }
        return depth
    }
}
