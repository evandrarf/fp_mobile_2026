import AVFoundation
import CoreLocation
import Foundation
import MapKit
import UIKit

enum NavTravelMode: String, CaseIterable, Identifiable {
    case driving
    case walking

    var id: String { rawValue }

    var label: String {
        switch self {
        case .driving: return "Kendaraan"
        case .walking: return "Jalan Kaki"
        }
    }

    var systemImage: String {
        switch self {
        case .driving: return "car.fill"
        case .walking: return "figure.walk"
        }
    }

    var mkTransportType: MKDirectionsTransportType {
        switch self {
        case .driving: return .automobile
        case .walking: return .walking
        }
    }
}

struct NavDestination: Identifiable, Hashable {
    let id = UUID()
    let title: String
    let areaLabel: String
    let latitude: Double
    let longitude: Double

    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
}

struct NavRouteStep: Identifiable {
    let id: Int
    let instruction: String
    let distanceMeters: Double
    let coordinate: CLLocationCoordinate2D
    let symbolName: String
    let isArrival: Bool
}

/// Mengelola perhitungan rute native via Apple MapKit (`MKDirections`),
/// pelacakan GPS live (`CLLocationManager`), progres turn-by-turn, auto-reroute,
/// dan panduan suara Bahasa Indonesia (`AVSpeechSynthesizer`).
@MainActor
final class RouteNavigationManager: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var travelMode: NavTravelMode = .driving
    @Published private(set) var route: MKRoute?
    @Published private(set) var routeCoordinates: [CLLocationCoordinate2D] = []
    @Published private(set) var steps: [NavRouteStep] = []
    @Published private(set) var userLocation: CLLocation?
    @Published private(set) var isLoading = false
    @Published var errorMessage: String?

    @Published var isGuiding = false
    @Published var voiceEnabled = true
    @Published var followUser = false
    @Published private(set) var activeStepIndex = 0
    @Published private(set) var hasArrived = false

    let destination: NavDestination

    private let locationManager = CLLocationManager()
    private let speechSynthesizer = AVSpeechSynthesizer()
    private var lastSpokenKey: String?
    private var lastRerouteDate: Date?
    private var activeDirections: MKDirections?

    init(destination: NavDestination) {
        self.destination = destination
        super.init()
        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        locationManager.distanceFilter = 3
        locationManager.activityType = .otherNavigation

        if let cached = LocationManager.shared.coordinates {
            self.userLocation = CLLocation(latitude: cached.lat, longitude: cached.lng)
        }
    }

    var activeStep: NavRouteStep? {
        guard steps.indices.contains(activeStepIndex) else { return nil }
        return steps[activeStepIndex]
    }

    var nextStepPreview: NavRouteStep? {
        let nextIdx = activeStepIndex + 1
        guard steps.indices.contains(nextIdx) else { return nil }
        return steps[nextIdx]
    }

    var distanceToActiveTurnMeters: Double {
        guard let step = activeStep else { return 0 }
        guard let loc = userLocation else { return step.distanceMeters }
        let stepLoc = CLLocation(latitude: step.coordinate.latitude, longitude: step.coordinate.longitude)
        return loc.distance(from: stepLoc)
    }

    var remainingMeters: Double {
        guard let route else { return 0 }
        guard !steps.isEmpty else { return route.distance }
        let idx = min(max(activeStepIndex, 0), steps.count - 1)
        let afterMeters = steps.dropFirst(idx).reduce(0.0) { $0 + $1.distanceMeters }
        if idx == steps.count - 1 {
            return distanceToActiveTurnMeters
        }
        return max(distanceToActiveTurnMeters, afterMeters)
    }

    var remainingSeconds: Double {
        guard let route else { return 0 }
        guard route.distance > 1 else { return route.expectedTravelTime }
        let ratio = min(1.5, max(0.0, remainingMeters / route.distance))
        return route.expectedTravelTime * ratio
    }

    // MARK: - Lifecycle

    func startLocationAndRoute() {
        let status = locationManager.authorizationStatus
        switch status {
        case .notDetermined:
            locationManager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            locationManager.startUpdatingLocation()
            if let loc = userLocation {
                Task { await calculateRoute(from: loc.coordinate) }
            }
        case .denied, .restricted:
            errorMessage = "Izin lokasi belum diaktifkan. Aktifkan akses lokasi di Pengaturan iOS untuk menghitung rute."
        @unknown default:
            break
        }
    }

    func switchTravelMode(_ mode: NavTravelMode) {
        guard travelMode != mode else { return }
        travelMode = mode
        if let loc = userLocation {
            Task { await calculateRoute(from: loc.coordinate) }
        }
    }

    func retryRoute() {
        let status = locationManager.authorizationStatus
        if status == .notDetermined {
            locationManager.requestWhenInUseAuthorization()
            return
        }
        if status == .denied || status == .restricted {
            errorMessage = "Izin lokasi ditolak. Aktifkan di Pengaturan iOS atau gunakan Apple Maps."
            return
        }
        locationManager.startUpdatingLocation()
        if let loc = userLocation {
            Task { await calculateRoute(from: loc.coordinate) }
        } else {
            errorMessage = "Menunggu sinyal GPS... Pastikan Layanan Lokasi aktif."
        }
    }

    func startGuidance() {
        guard !steps.isEmpty else { return }
        isGuiding = true
        followUser = true
        hasArrived = false
        lastSpokenKey = nil
        activeStepIndex = steps.count > 1 ? 1 : 0
        UIApplication.shared.isIdleTimerDisabled = true
        locationManager.startUpdatingLocation()

        if let first = activeStep {
            speak(
                "Memulai pengarahan menuju \(destination.title). \(first.instruction)",
                dedupeKey: "start_guidance"
            )
        }
    }

    func stopGuidance() {
        isGuiding = false
        followUser = false
        UIApplication.shared.isIdleTimerDisabled = false
        speechSynthesizer.stopSpeaking(at: .immediate)
    }

    func toggleVoice() {
        voiceEnabled.toggle()
        if !voiceEnabled {
            speechSynthesizer.stopSpeaking(at: .immediate)
        }
    }

    func cleanup() {
        activeDirections?.cancel()
        activeDirections = nil
        locationManager.stopUpdatingLocation()
        UIApplication.shared.isIdleTimerDisabled = false
        speechSynthesizer.stopSpeaking(at: .immediate)
    }

    // MARK: - MKDirections Route Calculation

    func calculateRoute(from origin: CLLocationCoordinate2D, announceReroute: Bool = false) async {
        activeDirections?.cancel()
        isLoading = true
        errorMessage = nil

        let request = MKDirections.Request()
        request.source = MKMapItem(placemark: MKPlacemark(coordinate: origin))
        request.destination = MKMapItem(placemark: MKPlacemark(coordinate: destination.coordinate))
        request.transportType = travelMode.mkTransportType
        request.requestsAlternateRoutes = false

        let directions = MKDirections(request: request)
        activeDirections = directions

        do {
            let response = try await directions.calculate()
            guard let firstRoute = response.routes.first else {
                errorMessage = "Rute tidak ditemukan untuk lokasi tujuan ini."
                isLoading = false
                return
            }

            self.route = firstRoute
            self.routeCoordinates = Self.extractCoordinates(from: firstRoute.polyline)
            self.steps = Self.buildSteps(from: firstRoute, destinationCoord: destination.coordinate)
            self.activeStepIndex = self.steps.count > 1 ? 1 : 0

            let destLoc = CLLocation(latitude: destination.latitude, longitude: destination.longitude)
            let originLoc = CLLocation(latitude: origin.latitude, longitude: origin.longitude)
            self.hasArrived = originLoc.distance(from: destLoc) <= 25.0

            if announceReroute, isGuiding, let step = activeStep {
                speak("Rute diperbarui. \(step.instruction)", dedupeKey: "reroute_\(Int(Date().timeIntervalSince1970 / 5))")
            }
        } catch {
            errorMessage = "Gagal menghitung rute: \(error.localizedDescription)"
        }

        isLoading = false
    }

    // MARK: - CLLocationManagerDelegate

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor [weak self] in
            guard let self else { return }
            if status == .authorizedWhenInUse || status == .authorizedAlways {
                self.errorMessage = nil
                self.locationManager.startUpdatingLocation()
                if let loc = self.userLocation, self.route == nil {
                    await self.calculateRoute(from: loc.coordinate)
                }
            } else if status == .denied || status == .restricted {
                self.errorMessage = "Izin lokasi diperlukan untuk menghitung rute dari posisi Anda."
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let latest = locations.last else { return }
        Task { @MainActor [weak self] in
            self?.handleLocationUpdate(latest)
        }
    }

    private func handleLocationUpdate(_ location: CLLocation) {
        self.userLocation = location

        if route == nil && !isLoading {
            Task { await calculateRoute(from: location.coordinate) }
            return
        }

        guard isGuiding, !steps.isEmpty else { return }

        // 1. Cek kedatangan di tujuan (<= 25 m)
        let destLoc = CLLocation(latitude: destination.latitude, longitude: destination.longitude)
        if location.distance(from: destLoc) <= 25.0 && !hasArrived {
            hasArrived = true
            activeStepIndex = steps.count - 1
            speak("Anda telah tiba di lokasi tujuan, \(destination.title).", dedupeKey: "arrived")
            return
        }

        // 2. Progres langkah belokan otomatis
        let nextIndex = resolveActiveStepIndex(for: location)
        if nextIndex != activeStepIndex {
            activeStepIndex = nextIndex
            if let step = activeStep {
                let dist = distanceToActiveTurnMeters
                let text = (step.isArrival || dist < 35)
                    ? step.instruction
                    : "Dalam \(Self.formatDistance(dist)), \(step.instruction)"
                speak(text, dedupeKey: "step_\(nextIndex)")
            }
        } else if let step = activeStep, activeStepIndex > 0 {
            let dist = distanceToActiveTurnMeters
            if dist >= 25 && dist <= 65 {
                speak("Sebentar lagi, \(step.instruction)", dedupeKey: "approach_\(activeStepIndex)")
            }
        }

        // 3. Auto-reroute jika keluar jalur > 65 m (throttle 12 detik)
        let offRoute = Self.distanceToPolylineMeters(point: location.coordinate, polyline: routeCoordinates)
        let now = Date()
        let canReroute = lastRerouteDate.map { now.timeIntervalSince($0) > 12 } ?? true
        if offRoute > 65.0 && !isLoading && canReroute {
            lastRerouteDate = now
            Task { await calculateRoute(from: location.coordinate, announceReroute: true) }
        }
    }

    private func resolveActiveStepIndex(for location: CLLocation) -> Int {
        let lastIdx = steps.count - 1
        let safeCurrent = min(max(activeStepIndex, 0), lastIdx)

        if safeCurrent == 0 && steps.count > 1 {
            let d0 = location.distance(from: CLLocation(latitude: steps[0].coordinate.latitude, longitude: steps[0].coordinate.longitude))
            let d1 = location.distance(from: CLLocation(latitude: steps[1].coordinate.latitude, longitude: steps[1].coordinate.longitude))
            if d0 > 20 || d1 < d0 {
                return 1
            }
        }

        if safeCurrent < lastIdx {
            let curCoord = steps[safeCurrent].coordinate
            let distCur = location.distance(from: CLLocation(latitude: curCoord.latitude, longitude: curCoord.longitude))
            if safeCurrent > 0 && distCur <= 28.0 {
                return safeCurrent + 1
            }

            let nextIdx = safeCurrent + 1
            if nextIdx < lastIdx {
                let nextCoord = steps[nextIdx].coordinate
                let distNext = location.distance(from: CLLocation(latitude: nextCoord.latitude, longitude: nextCoord.longitude))
                if distNext <= 28.0 {
                    return nextIdx + 1
                }
            }
        }
        return safeCurrent
    }

    // MARK: - Voice Guidance (AVSpeechSynthesizer)

    private func speak(_ text: String, dedupeKey: String) {
        guard voiceEnabled, !text.isEmpty else { return }
        if lastSpokenKey == dedupeKey { return }
        lastSpokenKey = dedupeKey

        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .interruptSpokenAudioAndMixWithOthers])
        try? session.setActive(true)

        speechSynthesizer.stopSpeaking(at: .immediate)
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: "id-ID") ?? AVSpeechSynthesisVoice(language: Locale.current.identifier)
        utterance.rate = AVSpeechUtteranceDefaultSpeechRate
        speechSynthesizer.speak(utterance)
    }

    // MARK: - Helpers

    private static func extractCoordinates(from polyline: MKPolyline) -> [CLLocationCoordinate2D] {
        var coords = [CLLocationCoordinate2D](
            repeating: kCLLocationCoordinate2DInvalid,
            count: polyline.pointCount
        )
        polyline.getCoordinates(&coords, range: NSRange(location: 0, length: polyline.pointCount))
        return coords.filter { CLLocationCoordinate2DIsValid($0) }
    }

    private static func buildSteps(from route: MKRoute, destinationCoord: CLLocationCoordinate2D) -> [NavRouteStep] {
        var result: [NavRouteStep] = []
        for (idx, step) in route.steps.enumerated() {
            let coords = extractCoordinates(from: step.polyline)
            let anchor = coords.first ?? destinationCoord
            let rawText = step.instructions.trimmingCharacters(in: .whitespacesAndNewlines)

            if rawText.isEmpty && idx == 0 {
                result.append(
                    NavRouteStep(
                        id: result.count,
                        instruction: "Mulai perjalanan mengikuti rute",
                        distanceMeters: step.distance,
                        coordinate: anchor,
                        symbolName: "location.north.fill",
                        isArrival: false
                    )
                )
                continue
            }
            guard !rawText.isEmpty else { continue }

            let lower = rawText.lowercased()
            let isArrival = lower.contains("tiba") || lower.contains("arrive") || lower.contains("tujuan")
            result.append(
                NavRouteStep(
                    id: result.count,
                    instruction: rawText,
                    distanceMeters: step.distance,
                    coordinate: anchor,
                    symbolName: inferSymbol(for: lower, isArrival: isArrival, isFirst: result.isEmpty),
                    isArrival: isArrival
                )
            )
        }

        // Pastikan selalu ada langkah penanda tiba di tujuan
        if result.last?.isArrival != true {
            result.append(
                NavRouteStep(
                    id: result.count,
                    instruction: "Anda tiba di lokasi tujuan",
                    distanceMeters: 0,
                    coordinate: destinationCoord,
                    symbolName: "flag.checkered",
                    isArrival: true
                )
            )
        }
        return result
    }

    private static func inferSymbol(for lowerInstruction: String, isArrival: Bool, isFirst: Bool) -> String {
        if isArrival { return "flag.checkered" }
        if lowerInstruction.contains("putar balik") || lowerInstruction.contains("u-turn") {
            return "arrow.uturn.left"
        }
        if lowerInstruction.contains("bundaran") || lowerInstruction.contains("roundabout") {
            return "arrow.triangle.2.circlepath"
        }
        if lowerInstruction.contains("kiri") || lowerInstruction.contains("left") {
            return "arrow.turn.up.left"
        }
        if lowerInstruction.contains("kanan") || lowerInstruction.contains("right") {
            return "arrow.turn.up.right"
        }
        if isFirst { return "location.north.fill" }
        return "arrow.up"
    }

    private static func distanceToPolylineMeters(
        point: CLLocationCoordinate2D,
        polyline: [CLLocationCoordinate2D]
    ) -> Double {
        guard !polyline.isEmpty else { return .greatestFiniteMagnitude }
        if polyline.count == 1 {
            return CLLocation(latitude: point.latitude, longitude: point.longitude)
                .distance(from: CLLocation(latitude: polyline[0].latitude, longitude: polyline[0].longitude))
        }

        var minDist = Double.greatestFiniteMagnitude
        let strideStep = max(1, polyline.count / 400)
        var i = 0
        while i < polyline.count - 1 {
            let nextIdx = min(i + strideStep, polyline.count - 1)
            let d = pointToSegmentMeters(p: point, a: polyline[i], b: polyline[nextIdx])
            if d < minDist { minDist = d }
            i = nextIdx
        }
        return minDist
    }

    private static func pointToSegmentMeters(
        p: CLLocationCoordinate2D,
        a: CLLocationCoordinate2D,
        b: CLLocationCoordinate2D
    ) -> Double {
        let latScale = 111_320.0
        let lngScale = 111_320.0 * cos(p.latitude * .pi / 180.0)
        let px = (p.longitude - a.longitude) * lngScale
        let py = (p.latitude - a.latitude) * latScale
        let bx = (b.longitude - a.longitude) * lngScale
        let by = (b.latitude - a.latitude) * latScale

        let lenSq = bx * bx + by * by
        let t = lenSq < 1e-6 ? 0.0 : min(1.0, max(0.0, (px * bx + py * by) / lenSq))
        let dx = px - t * bx
        let dy = py - t * by
        return sqrt(dx * dx + dy * dy)
    }

    static func formatDistance(_ meters: Double) -> String {
        let safe = max(0, meters)
        if safe < 15 { return "\(Int(safe.rounded())) m" }
        if safe < 1000 {
            let rounded5 = Int((safe / 5.0).rounded()) * 5
            return "\(rounded5) m"
        }
        return String(format: "%.1f km", locale: Locale(identifier: "id_ID"), safe / 1000.0)
    }

    static func formatDuration(_ seconds: Double) -> String {
        let totalMins = max(1, Int((seconds / 60.0).rounded()))
        let hours = totalMins / 60
        let mins = totalMins % 60
        if hours <= 0 { return "\(totalMins) mnt" }
        if mins == 0 { return "\(hours) jam" }
        return "\(hours) jam \(mins) mnt"
    }

    static func formatEtaClock(_ remainingSeconds: Double) -> String {
        let eta = Date().addingTimeInterval(remainingSeconds)
        let df = DateFormatter()
        df.locale = Locale(identifier: "id_ID")
        df.dateFormat = "HH:mm"
        return df.string(from: eta)
    }
}
