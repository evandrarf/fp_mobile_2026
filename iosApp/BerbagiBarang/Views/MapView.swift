import MapKit
import SwiftUI

struct MapView: View {
    let onItemClick: (String) -> Void

    @ObservedObject private var locationManager = LocationManager.shared

    @State private var items: [Item] = []
    @State private var isLoading = true
    @State private var selectedCategory = "Semua"
    @State private var onlyAvailable = true
    @State private var selectedItem: Item?
    @State private var navigationTarget: NavDestination?
    @State private var cameraPosition: MapCameraPosition = .region(
        MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: -7.2820, longitude: 112.7944),
            span: MKCoordinateSpan(latitudeDelta: 0.08, longitudeDelta: 0.08)
        )
    )

    private let filterCategories = ["Semua", "Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya"]

    private var filteredItems: [Item] {
        items.filter { item in
            let catOk = selectedCategory == "Semua" || item.category.caseInsensitiveCompare(selectedCategory) == .orderedSame
            let availOk = !onlyAvailable || item.isAvailable
            return catOk && availOk
        }
    }

    var body: some View {
        ZStack {
            Map(position: $cameraPosition) {
                UserAnnotation()
                ForEach(filteredItems) { item in
                    Annotation(item.title, coordinate: CLLocationCoordinate2D(latitude: item.latitude, longitude: item.longitude)) {
                        Button {
                            selectedItem = item
                        } label: {
                            ZStack {
                                Circle()
                                    .fill(pinColor(for: item))
                                    .frame(width: selectedItem?.id == item.id ? 38 : 30, height: selectedItem?.id == item.id ? 38 : 30)
                                    .overlay(Circle().stroke(.white, lineWidth: 2.5))
                                    .shadow(color: .black.opacity(0.25), radius: 4, y: 2)
                                Image(systemName: categorySymbol(for: item.category))
                                    .font(.system(size: selectedItem?.id == item.id ? 15 : 12, weight: .bold))
                                    .foregroundStyle(.white)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .mapStyle(.standard)
            .ignoresSafeArea(edges: .top)

            // Top Filter Overlay
            VStack(alignment: .leading, spacing: 8) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filterCategories, id: \.self) { cat in
                            let selected = selectedCategory == cat
                            Button {
                                selectedCategory = cat
                                selectedItem = nil
                            } label: {
                                Text(cat)
                                    .font(selected ? AppFont.labelBold(13) : AppFont.caption(13))
                                    .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .background(selected ? AppColors.primaryButton : AppColors.surface.opacity(0.95), in: Capsule())
                                    .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
                            }
                            .buttonStyle(.plain)
                        }

                        Button {
                            onlyAvailable.toggle()
                            selectedItem = nil
                        } label: {
                            HStack(spacing: 4) {
                                if onlyAvailable {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 11, weight: .bold))
                                }
                                Text("Tersedia")
                            }
                            .font(onlyAvailable ? AppFont.labelBold(13) : AppFont.caption(13))
                            .foregroundStyle(onlyAvailable ? AppColors.onPrimaryButton : AppColors.ink)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(onlyAvailable ? AppColors.primaryButton : AppColors.surface.opacity(0.95), in: Capsule())
                            .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 16)
                }

                // Legend Pill
                HStack(spacing: 10) {
                    if isLoading {
                        ProgressView().scaleEffect(0.7)
                    } else {
                        Text("\(filteredItems.count) barang")
                            .font(AppFont.labelBold(12))
                            .foregroundStyle(AppColors.ink)
                    }
                    legendDot(color: AppColors.brandGreen, label: "Tersedia")
                    if !onlyAvailable {
                        legendDot(color: Color.gray, label: "Didonasikan")
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(AppColors.surface.opacity(0.94), in: Capsule())
                .shadow(color: .black.opacity(0.08), radius: 4, y: 2)
                .padding(.horizontal, 16)

                Spacer()
            }
            .padding(.top, 10)

            // Floating GPS Center Button + Preview Card
            VStack(spacing: 12) {
                Spacer()
                HStack {
                    Spacer()
                    VStack(spacing: 10) {
                        Button {
                            Task { await loadItems() }
                        } label: {
                            Image(systemName: "arrow.clockwise")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(AppColors.ink)
                                .frame(width: 44, height: 44)
                                .background(AppColors.surface, in: Circle())
                                .shadow(color: .black.opacity(0.16), radius: 6, y: 3)
                        }
                        Button {
                            locationManager.requestLocation()
                            if let loc = locationManager.coordinates {
                                withAnimation {
                                    cameraPosition = .region(
                                        MKCoordinateRegion(
                                            center: CLLocationCoordinate2D(latitude: loc.lat, longitude: loc.lng),
                                            span: MKCoordinateSpan(latitudeDelta: 0.03, longitudeDelta: 0.03)
                                        )
                                    )
                                }
                            }
                        } label: {
                            Image(systemName: "location.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.white)
                                .frame(width: 44, height: 44)
                                .background(AppColors.brandGreen, in: Circle())
                                .shadow(color: .black.opacity(0.16), radius: 6, y: 3)
                        }
                    }
                    .padding(.trailing, 16)
                }

                if let item = selectedItem {
                    mapPreviewCard(for: item)
                        .padding(.horizontal, 16)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .padding(.bottom, 96)
        }
        .task {
            locationManager.requestLocation()
            await loadItems()
            if let loc = locationManager.coordinates {
                cameraPosition = .region(
                    MKCoordinateRegion(
                        center: CLLocationCoordinate2D(latitude: loc.lat, longitude: loc.lng),
                        span: MKCoordinateSpan(latitudeDelta: 0.05, longitudeDelta: 0.05)
                    )
                )
            }
        }
        .fullScreenCover(item: $navigationTarget) { dest in
            RouteNavigationView(destination: dest)
        }
    }

    private func pinColor(for item: Item) -> Color {
        if item.isPendingConfirmation { return AppColors.pendingAmber }
        if item.isAvailable { return AppColors.brandGreen }
        return Color.gray
    }

    private func legendDot(color: Color, label: String) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 8, height: 8)
            Text(label)
                .font(AppFont.caption(11))
                .foregroundStyle(AppColors.mutedInk)
        }
    }

    private func mapPreviewCard(for item: Item) -> some View {
        let distance = locationManager.coordinates.map {
            DistanceUtils.calculateDistanceKm(lat1: $0.lat, lng1: $0.lng, lat2: item.latitude, lng2: item.longitude)
        }

        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                AsyncImage(url: URL(string: item.photoUrl)) { phase in
                    if case .success(let img) = phase {
                        img.resizable().scaledToFill()
                    } else {
                        AppColors.surfaceElevated
                    }
                }
                .frame(width: 72, height: 72)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(item.title)
                            .font(AppFont.titleBold(15))
                            .foregroundStyle(AppColors.ink)
                            .lineLimit(1)
                        Spacer()
                        Button { selectedItem = nil } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                    }
                    Text("\(item.category) · \(item.areaLabel)")
                        .font(AppFont.caption(12))
                        .foregroundStyle(AppColors.mutedInk)
                        .lineLimit(1)
                    HStack(spacing: 8) {
                        StatusBadgeView(isAvailable: item.isAvailable, isPending: item.isPendingConfirmation, label: item.statusLabel)
                        if let distance {
                            Text(DistanceUtils.formatDistance(distance))
                                .font(AppFont.label(12))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                    }
                }
            }

            HStack(spacing: 10) {
                Button {
                    navigationTarget = NavDestination(
                        title: item.title,
                        areaLabel: item.areaLabel,
                        latitude: item.latitude,
                        longitude: item.longitude
                    )
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "arrow.triangle.turn.up.right.diamond")
                        Text("Rute")
                    }
                    .font(AppFont.labelBold(13))
                    .foregroundStyle(AppColors.ink)
                    .frame(maxWidth: .infinity)
                    .frame(height: 42)
                    .background(AppColors.surfaceElevated, in: Capsule())
                }

                Button {
                    onItemClick(item.id)
                } label: {
                    Text("Lihat Detail")
                        .font(AppFont.labelBold(13))
                        .foregroundStyle(AppColors.onPrimaryButton)
                        .frame(maxWidth: .infinity)
                        .frame(height: 42)
                        .background(AppColors.primaryButton, in: Capsule())
                }
            }
        }
        .padding(14)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .shadow(color: .black.opacity(0.18), radius: 12, y: 4)
    }

    private func openMaps(lat: Double, lng: Double, title: String) {
        let mapItem = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng)))
        mapItem.name = title
        mapItem.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving])
    }

    private func loadItems() async {
        isLoading = true
        if let fetched = try? await ItemRepository.fetchItems() {
            items = fetched
        }
        isLoading = false
    }
}
