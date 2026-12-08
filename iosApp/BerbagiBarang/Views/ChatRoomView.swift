import PhotosUI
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

    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var selectedImage: UIImage?
    @State private var showCamera = false
    @State private var showPhotoPicker = false
    @StateObject private var voiceManager = VoiceNoteManager()
    @State private var fullscreenPhotoUrl: String?
    @State private var toastMessage: String?

    private let quickReplies = [
        "Halo, apakah barang ini masih tersedia?",
        "Boleh saya ambil hari ini?",
        "Terima kasih banyak!"
    ]

    var body: some View {
        ZStack(alignment: .bottom) {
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
                                                Task { await sendMessage(reply, includeAttachment: false) }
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

                // Composer Bar + Photo Preview Strip
                VStack(spacing: 0) {
                    Rectangle().fill(AppColors.hairline).frame(height: 0.75)

                    if let selectedImage {
                        HStack(spacing: 10) {
                            ZStack(alignment: .topTrailing) {
                                Image(uiImage: selectedImage)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 62, height: 62)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                                Button {
                                    self.selectedImage = nil
                                    self.selectedPhotoItem = nil
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 10, weight: .bold))
                                        .foregroundStyle(.white)
                                        .frame(width: 20, height: 20)
                                        .background(Color.black.opacity(0.75), in: Circle())
                                }
                                .offset(x: 4, y: -4)
                            }

                            Text("Foto siap dikirim. Tambahkan keterangan (opsional) atau langsung kirim.")
                                .font(AppFont.caption(12))
                                .foregroundStyle(AppColors.mutedInk)
                                .lineLimit(2)

                            Spacer()
                        }
                        .padding(.horizontal, 14)
                        .padding(.top, 10)
                    }

                    if voiceManager.isRecording {
                        HStack(spacing: 10) {
                            Button {
                                voiceManager.cancelRecording()
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 18, weight: .semibold))
                                    .foregroundStyle(AppColors.alertRed)
                                    .frame(width: 38, height: 38)
                            }
                            .buttonStyle(.plain)

                            HStack(spacing: 10) {
                                Circle()
                                    .fill(AppColors.alertRed)
                                    .frame(width: 10, height: 10)
                                Text(formatAudioDuration(voiceManager.recordingSeconds))
                                    .font(AppFont.titleBold(14))
                                    .foregroundStyle(AppColors.ink)
                                    .monospacedDigit()

                                HStack(spacing: 3) {
                                    let factors: [CGFloat] = [0.45, 0.85, 0.65, 1.0, 0.72, 0.9, 0.5, 0.8, 0.6, 0.95]
                                    ForEach(Array(factors.enumerated()), id: \.offset) { _, f in
                                        let h = 6 + 18 * min(1, max(0.1, voiceManager.micAmplitude * f))
                                        Capsule()
                                            .fill(AppColors.alertRed)
                                            .frame(width: 3, height: h)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)

                                Text("Merekam")
                                    .font(AppFont.caption(11))
                                    .foregroundStyle(AppColors.mutedInk)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .background(AppColors.alertRed.opacity(0.12), in: Capsule())

                            Button {
                                Task { await finishAndSendVoiceNote() }
                            } label: {
                                ZStack {
                                    Circle()
                                        .fill(AppColors.brandGreen)
                                        .frame(width: 44, height: 44)
                                    Image(systemName: "paperplane.fill")
                                        .font(.system(size: 16, weight: .semibold))
                                        .foregroundStyle(.white)
                                }
                            }
                            .disabled(isSending)
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                    } else {
                        HStack(spacing: 10) {
                            Menu {
                                Button {
                                    showCamera = true
                                } label: {
                                    Label("Ambil dari Kamera", systemImage: "camera")
                                }
                                Button {
                                    showPhotoPicker = true
                                } label: {
                                    Label("Pilih dari Galeri", systemImage: "photo.on.rectangle")
                                }
                            } label: {
                                Image(systemName: "photo.badge.plus")
                                    .font(.system(size: 20))
                                    .foregroundStyle(AppColors.mutedInk)
                                    .frame(width: 38, height: 38)
                            }
                            .disabled(isSending)

                            TextField(
                                selectedImage != nil ? "Tulis keterangan foto..." : "Tulis pesan...",
                                text: $draftText,
                                axis: .vertical
                            )
                            .font(AppFont.body(15))
                            .foregroundStyle(AppColors.ink)
                            .lineLimit(1...4)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 10)
                            .background(AppColors.surfaceElevated, in: RoundedRectangle(cornerRadius: 22, style: .continuous))

                            let hasDraftOrPhoto = !draftText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || selectedImage != nil
                            Button {
                                if hasDraftOrPhoto {
                                    let text = draftText
                                    draftText = ""
                                    Task { await sendMessage(text, includeAttachment: true) }
                                } else {
                                    Task { await startVoiceRecording() }
                                }
                            } label: {
                                ZStack {
                                    Circle()
                                        .fill(hasDraftOrPhoto ? AppColors.primaryButton : AppColors.brandGreen)
                                        .frame(width: 44, height: 44)
                                    if isSending {
                                        ProgressView().tint(.white)
                                    } else if hasDraftOrPhoto {
                                        Image(systemName: "paperplane.fill")
                                            .font(.system(size: 16, weight: .semibold))
                                            .foregroundStyle(AppColors.onPrimaryButton)
                                    } else {
                                        Image(systemName: "mic.fill")
                                            .font(.system(size: 17, weight: .semibold))
                                            .foregroundStyle(.white)
                                    }
                                }
                            }
                            .disabled(isSending)
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                    }
                }
                .background(AppColors.surface)
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 76)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }

            // Fullscreen Photo Viewer Overlay
            if let photoUrl = fullscreenPhotoUrl {
                ZStack(alignment: .topTrailing) {
                    Color.black.opacity(0.95)
                        .ignoresSafeArea()
                        .onTapGesture { fullscreenPhotoUrl = nil }

                    AsyncImage(url: URL(string: photoUrl)) { phase in
                        switch phase {
                        case .success(let img):
                            img.resizable().scaledToFit()
                        case .failure:
                            Image(systemName: "photo")
                                .font(.system(size: 40))
                                .foregroundStyle(.white.opacity(0.6))
                        default:
                            ProgressView().tint(.white)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .padding(16)

                    Button {
                        fullscreenPhotoUrl = nil
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(Color.white.opacity(0.18), in: Circle())
                    }
                    .padding(.top, 16)
                    .padding(.trailing, 20)
                }
                .transition(.opacity)
            }
        }
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showCamera) {
            CameraPickerView { selectedImage = $0 }
        }
        .photosPicker(isPresented: $showPhotoPicker, selection: $selectedPhotoItem, matching: .images)
        .onChange(of: selectedPhotoItem) { _, newItem in
            Task {
                if let data = try? await newItem?.loadTransferable(type: Data.self),
                   let img = UIImage(data: data) {
                    selectedImage = img
                }
            }
        }
        .onAppear {
            NotificationService.shared.activeChatRoomId = roomId
            voiceManager.onAutoStopMaxDuration = {
                Task { await finishAndSendVoiceNote() }
            }
        }
        .onDisappear {
            voiceManager.cleanup()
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
                message: Text(
                    (msg.audioUrl?.isEmpty == false)
                        ? "Pesan suara ini akan dihapus dari obrolan."
                        : (msg.content.isEmpty ? "Foto ini akan dihapus dari obrolan." : "Pesan \"\(msg.content)\" akan dihapus dari obrolan.")
                ),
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
        let hasImage = (msg.imageUrl?.isEmpty == false)
        let hasAudio = (msg.audioUrl?.isEmpty == false)
        let hasText = !msg.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty

        return HStack {
            if isMe { Spacer(minLength: 48) }
            let bubbleShape = UnevenRoundedRectangle(
                topLeadingRadius: 18,
                bottomLeadingRadius: isMe ? 18 : 4,
                bottomTrailingRadius: isMe ? 4 : 18,
                topTrailingRadius: 18,
                style: .continuous
            )
            VStack(alignment: .trailing, spacing: 4) {
                if let urlStr = msg.imageUrl, !urlStr.isEmpty {
                    Button {
                        withAnimation { fullscreenPhotoUrl = urlStr }
                    } label: {
                        AsyncImage(url: URL(string: urlStr)) { phase in
                            switch phase {
                            case .success(let img):
                                img.resizable().scaledToFill()
                            default:
                                ZStack {
                                    AppColors.surfaceElevated
                                    ProgressView()
                                }
                            }
                        }
                        .frame(width: 230, height: 185)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }

                if let audioUrl = msg.audioUrl, !audioUrl.isEmpty {
                    let isActive = voiceManager.playingMessageId == msg.id
                    let isPlayingThis = isActive && voiceManager.isPlaying
                    let progress = isActive ? voiceManager.playbackProgress : 0
                    let durLabel = isPlayingThis
                        ? formatAudioDuration(voiceManager.currentPlaybackSec)
                        : formatAudioDuration(msg.audioDurationSec ?? 0)
                    let fgColor = isMe ? AppColors.onPrimaryButton : AppColors.ink

                    HStack(spacing: 10) {
                        Button {
                            voiceManager.togglePlay(messageId: msg.id, audioUrl: audioUrl)
                        } label: {
                            ZStack {
                                Circle()
                                    .fill(isMe ? Color.white.opacity(0.22) : AppColors.brandGreen)
                                    .frame(width: 40, height: 40)
                                Image(systemName: isPlayingThis ? "pause.fill" : "play.fill")
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(.white)
                            }
                        }
                        .buttonStyle(.plain)

                        VStack(alignment: .leading, spacing: 6) {
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Capsule()
                                        .fill(isMe ? Color.white.opacity(0.28) : AppColors.hairline)
                                        .frame(height: 5)
                                    Capsule()
                                        .fill(isMe ? Color.white : AppColors.brandGreen)
                                        .frame(width: max(0, geo.size.width * progress), height: 5)
                                }
                            }
                            .frame(height: 5)

                            HStack {
                                HStack(spacing: 4) {
                                    Image(systemName: "waveform")
                                        .font(.system(size: 11))
                                    Text("Pesan suara")
                                        .font(AppFont.caption(11))
                                }
                                .foregroundStyle(fgColor.opacity(0.85))
                                Spacer()
                                Text(durLabel)
                                    .font(AppFont.labelBold(11))
                                    .foregroundStyle(fgColor)
                                    .monospacedDigit()
                            }
                        }
                    }
                    .frame(width: 224)
                    .padding(.vertical, 2)
                }

                if hasText {
                    Text(msg.content)
                        .font(AppFont.body(15))
                        .foregroundStyle(isMe ? AppColors.onPrimaryButton : AppColors.ink)
                        .frame(maxWidth: (hasImage || hasAudio) ? 222 : nil, alignment: .leading)
                        .padding(.horizontal, hasImage ? 6 : 0)
                        .padding(.top, hasImage ? 4 : 0)
                }

                if let time = IndonesianDateFormatter.formatTime(msg.createdAt) {
                    Text(time)
                        .font(AppFont.caption(10))
                        .foregroundStyle(isMe ? AppColors.onPrimaryButton.opacity(0.75) : AppColors.mutedInk)
                        .padding(.horizontal, hasImage ? 6 : 0)
                }
            }
            .padding(hasImage ? 6 : 12)
            .background(
                isMe ? AppColors.primaryButton : AppColors.surface,
                in: bubbleShape
            )
            .overlay(
                bubbleShape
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

    private func startVoiceRecording() async {
        guard !isSending && !voiceManager.isRecording else { return }
        do {
            try await voiceManager.requestPermissionAndStart()
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal mengakses mikrofon."))
        }
    }

    private func finishAndSendVoiceNote() async {
        guard voiceManager.isRecording && !isSending else { return }
        guard let clip = voiceManager.stopRecordingAndRead() else {
            showToast("Rekaman terlalu singkat. Bicara minimal 1 detik.")
            return
        }

        isSending = true
        defer { isSending = false }
        do {
            let sent = try await ChatRepository.sendMessage(
                roomId: roomId,
                content: "",
                audioData: clip.data,
                audioDurationSec: clip.durationSec
            )
            if !messages.contains(where: { $0.id == sent.id }) {
                messages.append(sent)
            }
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal mengirim pesan suara."))
        }
    }

    private func sendMessage(_ text: String, includeAttachment: Bool) async {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let imageToSend = includeAttachment ? selectedImage : nil
        guard !clean.isEmpty || imageToSend != nil else { return }

        isSending = true
        defer { isSending = false }

        do {
            let compressedData = imageToSend.flatMap { ImageProcessor.compress($0, maxSide: 1200, quality: 0.78) }
            let sent = try await ChatRepository.sendMessage(
                roomId: roomId,
                content: clean,
                imageData: compressedData
            )
            if includeAttachment {
                selectedImage = nil
                selectedPhotoItem = nil
            }
            if !messages.contains(where: { $0.id == sent.id }) {
                messages.append(sent)
            }
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal mengirim pesan."))
        }
    }

    private func showToast(_ msg: String) {
        withAnimation { toastMessage = msg }
        Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            withAnimation { toastMessage = nil }
        }
    }
}
