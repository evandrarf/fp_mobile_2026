import Supabase
import SwiftUI

struct ChatRoomView: View {
    let roomId: String
    @Environment(\.dismiss) private var dismiss

    @State private var room: ChatRoom?
    @State private var messages: [ChatMessage] = []
    @State private var currentUid: String?
    @State private var draftText = ""
    @State private var isLoading = true
    @State private var isSending = false
    @State private var showDeleteRoomAlert = false
    @State private var messageToDelete: ChatMessage?

    private let quickReplies = [
        "Halo, apakah barang ini masih tersedia?",
        "Boleh saya ambil hari ini?",
        "Terima kasih banyak!"
    ]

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
                            .frame(width: 38, height: 38)
                            .background(AppColors.canvas, in: Circle())
                    }
                    .buttonStyle(.plain)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(peerTitle)
                            .font(AppFont.titleBold(16))
                            .foregroundStyle(AppColors.ink)
                            .lineLimit(1)
                        Text(room?.itemTitle ?? "Obrolan Donasi")
                            .font(AppFont.caption(12))
                            .foregroundStyle(AppColors.brandGreen)
                            .lineLimit(1)
                    }

                    Spacer()

                    Button { showDeleteRoomAlert = true } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 15))
                            .foregroundStyle(AppColors.alertRed)
                            .frame(width: 38, height: 38)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(AppColors.surface)

                // Messages List
                ScrollViewReader { proxy in
                    ScrollView(showsIndicators: false) {
                        LazyVStack(spacing: 10) {
                            if isLoading && messages.isEmpty {
                                ProgressView().padding(.top, 40)
                            } else if messages.isEmpty {
                                VStack(spacing: 12) {
                                    Text("Mulai percakapan untuk menyepakati waktu dan tempat pengambilan.")
                                        .font(AppFont.caption(13))
                                        .foregroundStyle(AppColors.mutedInk)
                                        .multilineTextAlignment(.center)
                                        .padding(.top, 36)

                                    VStack(spacing: 8) {
                                        ForEach(quickReplies, id: \.self) { reply in
                                            Button {
                                                Task { await sendMessage(reply) }
                                            } label: {
                                                Text(reply)
                                                    .font(AppFont.caption(13))
                                                    .foregroundStyle(AppColors.ink)
                                                    .padding(.horizontal, 14)
                                                    .padding(.vertical, 9)
                                                    .background(AppColors.surface, in: Capsule())
                                                    .overlay(Capsule().stroke(AppColors.hairline, lineWidth: 1))
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }
                                .padding(.horizontal, 24)
                            } else {
                                ForEach(messages) { msg in
                                    let isMe = msg.senderId.lowercased() == currentUid
                                    messageBubble(msg, isMe: isMe)
                                        .id(msg.id)
                                }
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 12)
                    }
                    .onChange(of: messages.count) { _, _ in
                        if let lastId = messages.last?.id {
                            withAnimation { proxy.scrollTo(lastId, anchor: .bottom) }
                        }
                    }
                }

                // Composer Bar
                HStack(spacing: 10) {
                    TextField("Tulis pesan...", text: $draftText, axis: .vertical)
                        .font(AppFont.body(15))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1...4)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(AppColors.surfaceElevated, in: RoundedRectangle(cornerRadius: 22, style: .continuous))

                    let canSend = !draftText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !isSending
                    Button {
                        let text = draftText
                        draftText = ""
                        Task { await sendMessage(text) }
                    } label: {
                        ZStack {
                            Circle()
                                .fill(canSend ? AppColors.primaryButton : AppColors.surfaceElevated)
                                .frame(width: 44, height: 44)
                            if isSending {
                                ProgressView().tint(AppColors.onPrimaryButton)
                            } else {
                                Image(systemName: "paperplane.fill")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(canSend ? AppColors.onPrimaryButton : AppColors.mutedInk)
                            }
                        }
                    }
                    .disabled(!canSend)
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(AppColors.surface)
            }
        }
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .onAppear {
            NotificationService.shared.activeChatRoomId = roomId
        }
        .onDisappear {
            if NotificationService.shared.activeChatRoomId == roomId {
                NotificationService.shared.activeChatRoomId = nil
            }
        }
        .alert("Hapus Obrolan?", isPresented: $showDeleteRoomAlert) {
            Button("Hapus", role: .destructive) {
                Task {
                    try? await ChatRepository.deleteRoom(roomId)
                    dismiss()
                }
            }
            Button("Batal", role: .cancel) {}
        } message: {
            Text("Semua pesan dalam ruang obrolan ini akan dihapus permanen.")
        }
        .alert(item: $messageToDelete) { msg in
            Alert(
                title: Text("Hapus Pesan?"),
                message: Text("Pesan ini akan dihapus dari obrolan."),
                primaryButton: .destructive(Text("Hapus")) {
                    Task {
                        try? await ChatRepository.deleteMessage(msg.id)
                        messages.removeAll { $0.id == msg.id }
                    }
                },
                secondaryButton: .cancel(Text("Batal"))
            )
        }
        .task {
            currentUid = await ChatRepository.currentUserId()
            await loadInitial()
            await runRealtimeAndPolling()
        }
    }

    private var peerTitle: String {
        guard let room else { return "Obrolan" }
        let isDonor = room.donorId.lowercased() == currentUid
        let name = (isDonor ? room.requesterName : room.donorName)?.trimmingCharacters(in: .whitespacesAndNewlines)
        return (name?.isEmpty == false) ? name! : (isDonor ? "Peminat" : "Donatur")
    }

    private func messageBubble(_ msg: ChatMessage, isMe: Bool) -> some View {
        HStack {
            if isMe { Spacer(minLength: 48) }
            VStack(alignment: .trailing, spacing: 4) {
                Text(msg.content)
                    .font(AppFont.body(15))
                    .foregroundStyle(isMe ? AppColors.onPrimaryButton : AppColors.ink)
                    .frame(alignment: .leading)
                if let time = IndonesianDateFormatter.formatTime(msg.createdAt) {
                    Text(time)
                        .font(AppFont.caption(10))
                        .foregroundStyle(isMe ? AppColors.onPrimaryButton.opacity(0.75) : AppColors.mutedInk)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(
                isMe ? AppColors.primaryButton : AppColors.surface,
                in: RoundedRectangle(cornerRadius: 18, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(isMe ? Color.clear : AppColors.hairline, lineWidth: 1)
            )
            .contextMenu {
                if isMe {
                    Button(role: .destructive) {
                        messageToDelete = msg
                    } label: {
                        Label("Hapus Pesan", systemImage: "trash")
                    }
                }
            }
            if !isMe { Spacer(minLength: 48) }
        }
    }

    private func loadInitial() async {
        isLoading = true
        async let fetchedRoom = try? ChatRepository.fetchRoomById(roomId)
        async let fetchedMsgs = try? ChatRepository.fetchMessages(roomId: roomId)
        room = await fetchedRoom
        if let m = await fetchedMsgs { messages = m }
        isLoading = false
        await ChatRepository.markRoomMessagesAsRead(roomId: roomId)
    }

    private func runRealtimeAndPolling() async {
        let channel = SupabaseManager.client.realtimeV2.channel("ios_chat_\(roomId)")
        let inserts = channel.postgresChange(
            InsertAction.self,
            schema: "public",
            table: "chat_messages",
            filter: .eq("room_id", value: roomId)
        )
        await channel.subscribe()

        await withTaskGroup(of: Void.self) { group in
            group.addTask {
                for await action in inserts {
                    if let msg = try? action.decodeRecord(as: ChatMessage.self, decoder: JSONDecoder()) {
                        await MainActor.run {
                            if !self.messages.contains(where: { $0.id == msg.id }) {
                                self.messages.append(msg)
                            }
                        }
                        await ChatRepository.markRoomMessagesAsRead(roomId: self.roomId)
                    }
                }
            }
            group.addTask {
                while !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 4_000_000_000)
                    if let latest = try? await ChatRepository.fetchMessages(roomId: self.roomId) {
                        await MainActor.run { self.messages = latest }
                        await ChatRepository.markRoomMessagesAsRead(roomId: self.roomId)
                    }
                }
            }
        }
        await SupabaseManager.client.realtimeV2.removeChannel(channel)
    }

    private func sendMessage(_ text: String) async {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        isSending = true
        defer { isSending = false }
        if let sent = try? await ChatRepository.sendMessage(roomId: roomId, content: clean) {
            if !messages.contains(where: { $0.id == sent.id }) {
                messages.append(sent)
            }
        }
    }
}
