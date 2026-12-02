import SwiftUI

struct ChatListView: View {
    let onRoomClick: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var rooms: [ChatRoom] = []
    @State private var unreadByRoom: [String: Int] = [:]
    @State private var currentUid: String?
    @State private var selectedFilter = 0 // 0 = Semua, 1 = Barang Dicari, 2 = Donasi Saya
    @State private var isLoading = true
    @State private var roomToDelete: ChatRoom?

    private var filteredRooms: [ChatRoom] {
        guard let uid = currentUid else { return rooms }
        switch selectedFilter {
        case 1: return rooms.filter { $0.requesterId.lowercased() == uid }
        case 2: return rooms.filter { $0.donorId.lowercased() == uid }
        default: return rooms
        }
    }

    private var totalUnread: Int {
        unreadByRoom.values.reduce(0, +)
    }

    var body: some View {
        ZStack {
            AppColors.canvas.ignoresSafeArea()

            VStack(spacing: 0) {
                // Header
                HStack(spacing: 12) {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(AppColors.ink)
                            .frame(width: 40, height: 40)
                            .background(AppColors.surface, in: Circle())
                    }
                    .buttonStyle(.plain)

                    Text("Obrolan")
                        .font(AppFont.display(22))
                        .foregroundStyle(AppColors.ink)

                    if totalUnread > 0 {
                        Text("\(totalUnread) baru")
                            .font(AppFont.labelBold(11))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(AppColors.alertRed, in: Capsule())
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 10)

                // Filter Pills
                HStack(spacing: 8) {
                    filterPill("Semua (\(rooms.count))", index: 0)
                    filterPill("Barang Dicari", index: 1)
                    filterPill("Donasi Saya", index: 2)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 12)

                if isLoading && rooms.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if filteredRooms.isEmpty {
                    VStack(spacing: 8) {
                        Image(systemName: "bubble.left.and.bubble.right")
                            .font(.system(size: 36))
                            .foregroundStyle(AppColors.mutedInk)
                        Text("Belum ada obrolan")
                            .font(AppFont.titleBold(16))
                            .foregroundStyle(AppColors.ink)
                        Text("Mulai obrolan dari halaman detail barang yang kamu minati.")
                            .font(AppFont.caption(13))
                            .foregroundStyle(AppColors.mutedInk)
                            .multilineTextAlignment(.center)
                    }
                    .padding(32)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List {
                        ForEach(filteredRooms) { room in
                            roomRow(room)
                                .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                                .listRowSeparator(.hidden)
                                .listRowBackground(Color.clear)
                                .swipeActions(edge: .trailing) {
                                    Button(role: .destructive) {
                                        roomToDelete = room
                                    } label: {
                                        Label("Hapus", systemImage: "trash")
                                    }
                                }
                        }
                    }
                    .listStyle(.plain)
                    .scrollContentBackground(.hidden)
                    .refreshable {
                        await loadRooms()
                    }
                }
            }
        }
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .alert(item: $roomToDelete) { room in
            Alert(
                title: Text("Hapus Obrolan?"),
                message: Text("Semua pesan di obrolan \"\(room.itemTitle)\" akan dihapus permanen."),
                primaryButton: .destructive(Text("Hapus")) {
                    Task {
                        try? await ChatRepository.deleteRoom(room.id)
                        await loadRooms()
                    }
                },
                secondaryButton: .cancel(Text("Batal"))
            )
        }
        .task {
            currentUid = await ChatRepository.currentUserId()
            await loadRooms()
        }
    }

    private func filterPill(_ title: String, index: Int) -> some View {
        let selected = selectedFilter == index
        return Button { selectedFilter = index } label: {
            Text(title)
                .font(selected ? AppFont.labelBold(12) : AppFont.caption(12))
                .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                .padding(.horizontal, 13)
                .padding(.vertical, 8)
                .background(selected ? AppColors.primaryButton : AppColors.surface, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func roomRow(_ room: ChatRoom) -> some View {
        let isDonor = room.donorId.lowercased() == currentUid
        let peerName = (isDonor ? room.requesterName : room.donorName)?.trimmingCharacters(in: .whitespacesAndNewlines)
        let displayPeer = (peerName?.isEmpty == false) ? peerName! : (isDonor ? "Peminat" : "Donatur")
        let unread = unreadByRoom[room.id] ?? 0
        let timeLabel = IndonesianDateFormatter.formatTime(room.lastMessageAt ?? room.createdAt)

        return Button { onRoomClick(room.id) } label: {
            HStack(spacing: 12) {
                ZStack(alignment: .topLeading) {
                    AsyncImage(url: URL(string: room.itemPhotoUrl ?? "")) { phase in
                        if case .success(let img) = phase {
                            img.resizable().scaledToFill()
                        } else {
                            AppColors.availableBg
                        }
                    }
                    .frame(width: 52, height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                    if unread > 0 {
                        Circle()
                            .fill(AppColors.alertRed)
                            .frame(width: 12, height: 12)
                            .overlay(Circle().stroke(AppColors.surface, lineWidth: 2))
                            .offset(x: -3, y: -3)
                    }
                }

                VStack(alignment: .leading, spacing: 3) {
                    HStack {
                        Text(displayPeer)
                            .font(AppFont.titleBold(15))
                            .foregroundStyle(AppColors.ink)
                            .lineLimit(1)
                        Spacer()
                        if let timeLabel {
                            Text(timeLabel)
                                .font(AppFont.caption(11))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                    }

                    Text(room.itemTitle)
                        .font(AppFont.label(12))
                        .foregroundStyle(AppColors.brandGreen)
                        .lineLimit(1)

                    HStack {
                        Text(room.lastMessage?.isEmpty == false ? room.lastMessage! : "Belum ada pesan")
                            .font(unread > 0 ? AppFont.labelBold(13) : AppFont.caption(13))
                            .foregroundStyle(unread > 0 ? AppColors.ink : AppColors.mutedInk)
                            .lineLimit(1)
                        Spacer()
                        if unread > 0 {
                            Text(unread > 99 ? "99+" : "\(unread)")
                                .font(AppFont.labelBold(11))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(AppColors.alertRed, in: Capsule())
                        }
                    }
                }
            }
            .padding(12)
            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func loadRooms() async {
        if rooms.isEmpty { isLoading = true }
        async let fetchedRooms = try? ChatRepository.fetchMyRooms()
        async let fetchedUnread = ChatRepository.fetchUnreadCountsByRoom()
        if let r = await fetchedRooms { rooms = r }
        unreadByRoom = await fetchedUnread
        isLoading = false
    }
}
