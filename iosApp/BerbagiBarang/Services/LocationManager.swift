import CoreLocation
import Foundation

enum DistanceUtils {
    static func calculateDistanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double) -> Double {
        let earthRadiusKm = 6371.0
        let dLat = (lat2 - lat1) * .pi / 180.0
        let dLng = (lng2 - lng1) * .pi / 180.0
        let a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1 * .pi / 180.0) * cos(lat2 * .pi / 180.0) *
            sin(dLng / 2) * sin(dLng / 2)
        let c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    static func formatDistance(_ km: Double) -> String {
        if km < 0.01 { return "< 10 m" }
        if km < 1.0 {
            let meters = Int((km * 1000).rounded())
            return "\(meters) m"
        }
        return String(format: "%.1f km", locale: Locale(identifier: "id_ID"), km)
    }
}

@MainActor
final class LocationManager: NSObject, ObservableObject, CLLocationManagerDelegate {
    static let shared = LocationManager()

    @Published var coordinates: UserCoordinates?
    @Published var areaLabel: String?
    @Published var isLocating = false
    @Published var authorizationStatus: CLAuthorizationStatus = .notDetermined

    private let manager = CLLocationManager()
    private let geocoder = CLGeocoder()
    private var locationContinuations: [CheckedContinuation<UserCoordinates?, Never>] = []

    private override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        authorizationStatus = manager.authorizationStatus
    }

    func requestLocation() {
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            isLocating = true
            manager.requestLocation()
        default:
            break
        }
    }

    func fetchCurrentPlace() async -> LocationPlace? {
        let coords: UserCoordinates?
        if let existing = coordinates {
            coords = existing
        } else {
            coords = await fetchCoordinatesAsync()
        }
        guard let coords else { return nil }
        let (kel, kec) = await reverseGeocode(lat: coords.lat, lng: coords.lng)
        if !kel.isEmpty || !kec.isEmpty {
            areaLabel = [kel, kec].filter { !$0.isEmpty }.joined(separator: ", ")
        }
        return LocationPlace(lat: coords.lat, lng: coords.lng, kelurahan: kel, kecamatan: kec)
    }

    private func fetchCoordinatesAsync() async -> UserCoordinates? {
        if manager.authorizationStatus == .notDetermined {
            manager.requestWhenInUseAuthorization()
            try? await Task.sleep(nanoseconds: 700_000_000)
        }
        guard manager.authorizationStatus == .authorizedWhenInUse ||
                manager.authorizationStatus == .authorizedAlways else {
            return nil
        }
        if let last = manager.location {
            let c = UserCoordinates(lat: last.coordinate.latitude, lng: last.coordinate.longitude)
            coordinates = c
            return c
        }
        return await withCheckedContinuation { cont in
            locationContinuations.append(cont)
            isLocating = true
            manager.requestLocation()
        }
    }

    func reverseGeocode(lat: Double, lng: Double) async -> (kelurahan: String, kecamatan: String) {
        let loc = CLLocation(latitude: lat, longitude: lng)
        do {
            let placemarks = try await geocoder.reverseGeocodeLocation(loc)
            if let pm = placemarks.first {
                let kel = pm.subLocality ?? pm.thoroughfare ?? ""
                let kec = pm.locality ?? pm.subAdministrativeArea ?? ""
                return (kel, kec)
            }
        } catch {
            // fallback kosong jika offline
        }
        return ("", "")
    }

    // MARK: - CLLocationManagerDelegate

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor in
            self.authorizationStatus = status
            if status == .authorizedWhenInUse || status == .authorizedAlways {
                self.isLocating = true
                manager.requestLocation()
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last else { return }
        let coords = UserCoordinates(lat: loc.coordinate.latitude, lng: loc.coordinate.longitude)
        Task { @MainActor in
            self.coordinates = coords
            self.isLocating = false
            let pending = self.locationContinuations
            self.locationContinuations.removeAll()
            pending.forEach { $0.resume(returning: coords) }

            let (kel, kec) = await self.reverseGeocode(lat: coords.lat, lng: coords.lng)
            let label = [kel, kec].filter { !$0.isEmpty }.joined(separator: ", ")
            if !label.isEmpty {
                self.areaLabel = label
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in
            self.isLocating = false
            let pending = self.locationContinuations
            self.locationContinuations.removeAll()
            pending.forEach { $0.resume(returning: self.coordinates) }
        }
    }
}
