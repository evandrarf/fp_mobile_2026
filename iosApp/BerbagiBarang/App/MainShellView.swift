import SwiftUI

enum MainTab: Int, CaseIterable {
    case home, map, donate, search, profile

    var icon: String {
        switch self {
        case .home: return "house"
        case .map: return "map"
        case .donate: return "plus.circle"
        case .search: return "photo.badge.magnifyingglass"
        case .profile: return "person"
        }
    }

    var selectedIcon: String {
        switch self {
        case .home: return "house.fill"
        case .map: return "map.fill"
        case .donate: return "plus.circle.fill"
        case .search: return "photo.badge.magnifyingglass"
        case .profile: return "person.fill"
        }
    }
}

enum AppRoute: Hashable {
    case itemDetail(String)
    case chatList
    case chatRoom(String)
}

struct MainShellView: View {
    let userId: String

    @ObservedObject private var notificationService = NotificationService.shared
    @State private var selectedTab: MainTab = .home
    @State private var path: [AppRoute] = []

    var body: some View {
        NavigationStack(path: $path) {
            ZStack(alignment: .bottom) {
                Group {
                    switch selectedTab {
                    case .home:
                        HomeView(
                            onItemClick: { path.append(.itemDetail($0)) },
                            onChatClick: { path.append(.chatList) },
                            onOpenMap: { selectedTab = .map }
                        )
                    case .map:
                        MapView(onItemClick: { path.append(.itemDetail($0)) })
                    case .donate:
                        DonateView()
                    case .search:
                        VisualSearchView(onItemClick: { path.append(.itemDetail($0)) })
                    case .profile:
                        ProfileView(onOpenChats: { path.append(.chatList) })
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                // Signature Floating Pill Bottom Navigation Bar (Dribbble + Dark Mode)
                HStack {
                    ForEach(MainTab.allCases, id: \.self) { tab in
                        let isSelected = selectedTab == tab
                        Button {
                            withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                                selectedTab = tab
                            }
                        } label: {
                            ZStack {
                                Circle()
                                    .fill(isSelected ? AppColors.primaryButton : Color.clear)
                                    .frame(width: 48, height: 48)
                                Image(systemName: isSelected ? tab.selectedIcon : tab.icon)
                                    .font(.system(size: 20, weight: .regular))
                                    .foregroundStyle(isSelected ? AppColors.onPrimaryButton : AppColors.ink)
                            }
                        }
                        .buttonStyle(.plain)
                        if tab != MainTab.allCases.last {
                            Spacer()
                        }
                    }
                }
                .padding(.horizontal, 8)
                .frame(height: 64)
                .background(AppColors.surface, in: Capsule())
                .overlay(Capsule().stroke(AppColors.hairline.opacity(0.75), lineWidth: 1))
                .shadow(color: .black.opacity(0.14), radius: 14, y: 6)
                .padding(.horizontal, 24)
                .padding(.bottom, 10)
            }
            .navigationDestination(for: AppRoute.self) { route in
                switch route {
                case .itemDetail(let itemId):
                    ItemDetailView(
                        itemId: itemId,
                        onOpenChatRoom: { path.append(.chatRoom($0)) },
                        onOpenChatList: { path.append(.chatList) }
                    )
                case .chatList:
                    ChatListView(onRoomClick: { path.append(.chatRoom($0)) })
                case .chatRoom(let roomId):
                    ChatRoomView(roomId: roomId)
                }
            }
        }
        .onAppear {
            notificationService.requestPermission()
            notificationService.startListening(userId: userId)
        }
        .onChange(of: notificationService.pendingDeepLink) { _, link in
            guard let link else { return }
            notificationService.pendingDeepLink = nil
            switch link {
            case .itemDetail(let id):
                path.append(.itemDetail(id))
            case .chatRoom(let roomId):
                path.append(.chatRoom(roomId))
            }
        }
    }
}
