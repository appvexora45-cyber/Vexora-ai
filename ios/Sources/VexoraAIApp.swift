import SwiftUI
import Security
import UIKit

@main
struct VexoraAIApp: App {
    @StateObject private var model = VexoraAppModel()

    var body: some Scene {
        WindowGroup {
            VexoraRootView()
                .environmentObject(model)
                .preferredColorScheme(.dark)
                .task { await model.restoreSession() }
        }
    }
}

struct SupabaseSession: Codable {
    let access_token: String
    let refresh_token: String
    let expires_in: Int?
    let expires_at: Double?
    let user: SupabaseUser?
}

struct SupabaseUser: Codable {
    let id: String
    let email: String?
}

private enum SessionVault {
    private static let service = "com.vexora.ai.session"
    private static let account = "supabase"

    static func save(_ session: SupabaseSession) throws {
        let data = try JSONEncoder().encode(session)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
        var insert = query
        insert[kSecValueData as String] = data
        insert[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(insert as CFDictionary, nil)
        guard status == errSecSuccess else {
            throw NSError(domain: NSOSStatusErrorDomain, code: Int(status))
        }
    }

    static func load() -> SupabaseSession? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(SupabaseSession.self, from: data)
    }

    static func clear() {
        SecItemDelete([
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ] as CFDictionary)
    }
}

@MainActor
final class VexoraAppModel: ObservableObject {
    @Published var session: SupabaseSession?
    @Published var messages: [ChatLine] = [
        ChatLine(role: .assistant, text: "Assalam-o-alaikum! Main VEXORA hoon. Aap kya karna chahenge?")
    ]
    @Published var input = ""
    @Published var email = ""
    @Published var password = ""
    @Published var isBusy = false
    @Published var status = ""
    @Published var isSignUp = false
    @Published var mediaPrompt = ""
    @Published var mediaBusy = false
    @Published var mediaStatus = ""
    @Published var generatedImageData: Data?
    @Published var videoInteractionId = ""
    @Published var generatedVideoURL: URL?
    @Published var generatedVoiceURL: URL?

    private let baseURL: URL? = {
        guard let raw = Bundle.main.object(forInfoDictionaryKey: "VEXORA_SUPABASE_URL") as? String,
              raw.hasPrefix("https://"), !raw.contains("YOUR_PROJECT_REF") else { return nil }
        return URL(string: raw.trimmingCharacters(in: CharacterSet(charactersIn: "/")))
    }()

    private var publishableKey: String {
        let value = Bundle.main.object(forInfoDictionaryKey: "VEXORA_SUPABASE_PUBLISHABLE_KEY") as? String ?? ""
        return value.hasPrefix("sb_publishable_") || value.hasPrefix("eyJ") ? value : ""
    }

    var isConfigured: Bool { baseURL != nil && !publishableKey.isEmpty }

    func restoreSession() async {
        guard isConfigured, let saved = SessionVault.load() else { return }
        session = await refreshed(saved)
    }

    func authenticate() async {
        guard isConfigured else {
            status = "iOS app config missing hai. VEXORA_SUPABASE_URL aur VEXORA_SUPABASE_PUBLISHABLE_KEY configure karein."
            return
        }
        guard email.contains("@"), password.count >= 8 else {
            status = "Valid email aur kam az kam 8-character password enter karein."
            return
        }
        isBusy = true
        defer { isBusy = false }
        do {
            let path = isSignUp ? "/auth/v1/signup" : "/auth/v1/token?grant_type=password"
            let data = try await request(path: path, method: "POST", body: [
                "email": email.trimmingCharacters(in: .whitespacesAndNewlines),
                "password": password
            ])
            if let access = data["access_token"] as? String,
               let refresh = data["refresh_token"] as? String {
                let value = SupabaseSession(
                    access_token: access,
                    refresh_token: refresh,
                    expires_in: data["expires_in"] as? Int,
                    expires_at: data["expires_at"] as? Double,
                    user: decodeUser(data["user"])
                )
                try SessionVault.save(value)
                session = value
                password = ""
                status = "Signed in."
            } else if isSignUp {
                status = "Account request complete. Email confirmation required ho sakti hai; inbox check karein, phir sign in karein."
                isSignUp = false
            } else {
                status = "Supabase ne session return nahi kiya."
            }
        } catch {
            status = error.localizedDescription
        }
    }

    func signOut() async {
        if let token = await accessToken() {
            _ = try? await request(path: "/auth/v1/logout", method: "POST", token: token, body: [:])
        }
        SessionVault.clear()
        session = nil
        messages = [ChatLine(role: .assistant, text: "Aap sign out ho gaye hain.")]
        status = "Signed out."
    }

    func sendMessage() async {
        let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.count <= 12000, !isBusy else { return }
        guard session != nil else { status = "Pehle sign in karein."; return }
        input = ""
        messages.append(ChatLine(role: .user, text: text))
        isBusy = true
        status = "VEXORA soch raha hai…"
        defer { isBusy = false }
        do {
            guard let token = await accessToken(), let baseURL else {
                throw VexoraError.message("Session expire ho gayi. Dobara sign in karein.")
            }
            let history = messages.suffix(30).map { line in
                ["role": line.role.rawValue, "content": line.text]
            }
            let data = try await request(
                path: "/functions/v1/chat",
                method: "POST",
                token: token,
                body: [
                    "messages": history,
                    "timezone": TimeZone.current.identifier
                ]
            )
            if let reply = data["reply"] as? String, !reply.isEmpty {
                messages.append(ChatLine(role: .assistant, text: reply))
                status = "Connected · Supabase"
            } else if data["function_call"] != nil {
                messages.append(ChatLine(role: .assistant, text: "Yeh device-control action abhi Android native app mein supported hai. iPhone par isay execute nahi kiya gaya."))
                status = "Action not run on iPhone."
            } else {
                throw VexoraError.message((data["error"] as? String) ?? "AI response empty hai.")
            }
            _ = baseURL
        } catch {
            messages.append(ChatLine(role: .assistant, text: "Maazrat, request complete nahi hui: \(error.localizedDescription)"))
            status = "Connection error."
        }
    }

    func generateImage() async {
        let prompt = mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !prompt.isEmpty, prompt.count <= 4000, !mediaBusy else { mediaStatus = "Image prompt 1 se 4000 characters ka hona chahiye."; return }
        guard let token = await accessToken() else { mediaStatus = "Pehle sign in karein."; return }
        mediaBusy = true
        mediaStatus = "Image generate ho rahi hai…"
        generatedImageData = nil
        defer { mediaBusy = false }
        do {
            let data = try await request(path: "/functions/v1/media", method: "POST", token: token, body: ["action": "generate_image", "prompt": prompt])
            guard let encoded = data["image_base64"] as? String, let image = Data(base64Encoded: encoded), !image.isEmpty else { throw VexoraError.message("Image response decode nahi ho saka.") }
            generatedImageData = image
            mediaStatus = "Image ready · Gemini"
        } catch { mediaStatus = error.localizedDescription }
    }

    func generateVoice() async {
        let text = mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, text.count <= 5000, !mediaBusy else {
            mediaStatus = "Voice text 1 se 5000 characters ka hona chahiye."
            return
        }
        guard let token = await accessToken() else { mediaStatus = "Pehle sign in karein."; return }
        mediaBusy = true
        mediaStatus = "Voice generate ho rahi hai…"
        generatedVoiceURL = nil
        defer { mediaBusy = false }
        do {
            let data = try await request(
                path: "/functions/v1/media",
                method: "POST",
                token: token,
                body: ["action": "generate_voice", "text": text]
            )
            guard let encoded = data["audio_base64"] as? String,
                  let bytes = Data(base64Encoded: encoded), !bytes.isEmpty else {
                throw VexoraError.message((data["error"] as? String) ?? "Voice response decode nahi ho saka.")
            }
            let mime = (data["mime_type"] as? String ?? "audio/mpeg").lowercased()
            let ext = mime.contains("wav") ? "wav" : "mp3"
            let file = FileManager.default.temporaryDirectory
                .appendingPathComponent("VEXORA-voice-" + UUID().uuidString + "." + ext)
            try bytes.write(to: file, options: .atomic)
            generatedVoiceURL = file
            mediaStatus = "Voice ready · Fish Audio"
        } catch {
            mediaStatus = error.localizedDescription
        }
    }

    func startVideo() async {
        let prompt = mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !prompt.isEmpty, prompt.count <= 3000, !mediaBusy else { mediaStatus = "Video prompt 1 se 3000 characters ka hona chahiye."; return }
        guard let token = await accessToken() else { mediaStatus = "Pehle sign in karein."; return }
        mediaBusy = true
        mediaStatus = "Video job start ho rahi hai…"
        generatedVideoURL = nil
        defer { mediaBusy = false }
        do {
            let data = try await request(path: "/functions/v1/media", method: "POST", token: token, body: ["action": "start_video", "prompt": prompt])
            guard let id = data["interaction_id"] as? String, !id.isEmpty else { throw VexoraError.message("Video job ID nahi mili.") }
            videoInteractionId = id
            mediaStatus = "Video job submitted. Status check karein."
        } catch { mediaStatus = error.localizedDescription }
    }

    func checkVideo() async {
        guard !videoInteractionId.isEmpty, !mediaBusy else { return }
        guard let token = await accessToken() else { mediaStatus = "Pehle sign in karein."; return }
        mediaBusy = true
        mediaStatus = "Video status check ho raha hai…"
        defer { mediaBusy = false }
        do {
            let data = try await request(path: "/functions/v1/media", method: "POST", token: token, body: ["action": "video_status", "interaction_id": videoInteractionId])
            if let providerError = data["error"] as? String, !providerError.isEmpty {
                mediaStatus = providerError
            } else if let encoded = data["video_base64"] as? String, let bytes = Data(base64Encoded: encoded), !bytes.isEmpty {
                let file = FileManager.default.temporaryDirectory.appendingPathComponent("VEXORA-" + UUID().uuidString + ".mp4")
                try bytes.write(to: file, options: .atomic)
                generatedVideoURL = file
                mediaStatus = "Video ready. Share ya save karein."
            } else if let uri = data["video_uri"] as? String, let url = URL(string: uri), url.scheme == "https" {
                generatedVideoURL = url
                mediaStatus = "Video ready."
            } else { mediaStatus = "Video abhi process ho rahi hai. Kuch der baad dobara check karein." }
        } catch { mediaStatus = error.localizedDescription }
    }
    private func accessToken() async -> String? {
        guard let current = session else { return nil }
        let expiry = current.expires_at ?? Date().timeIntervalSince1970 + Double(current.expires_in ?? 3600)
        if expiry > Date().timeIntervalSince1970 + 60 { return current.access_token }
        let refreshedSession = await refreshed(current)
        return refreshedSession?.access_token
    }

    private func refreshed(_ current: SupabaseSession) async -> SupabaseSession? {
        let expiry = current.expires_at ?? 0
        if expiry > Date().timeIntervalSince1970 + 60 {
            session = current
            return current
        }
        do {
            let data = try await request(path: "/auth/v1/token?grant_type=refresh_token", method: "POST", body: [
                "refresh_token": current.refresh_token
            ])
            guard let access = data["access_token"] as? String,
                  let refresh = data["refresh_token"] as? String else { throw VexoraError.message("Refresh response invalid.") }
            let value = SupabaseSession(
                access_token: access,
                refresh_token: refresh,
                expires_in: data["expires_in"] as? Int,
                expires_at: data["expires_at"] as? Double,
                user: decodeUser(data["user"])
            )
            try SessionVault.save(value)
            session = value
            return value
        } catch {
            SessionVault.clear()
            session = nil
            status = "Session expire ho gayi. Dobara sign in karein."
            return nil
        }
    }

    private func decodeUser(_ value: Any?) -> SupabaseUser? {
        guard let object = value as? [String: Any],
              let id = object["id"] as? String else { return nil }
        return SupabaseUser(id: id, email: object["email"] as? String)
    }

    private func request(path: String, method: String, token: String? = nil, body: [String: Any]) async throws -> [String: Any] {
        guard let baseURL else { throw VexoraError.message("Supabase URL configured nahi hai.") }
        guard let endpoint = URL(string: baseURL.absoluteString + path) else { throw VexoraError.message("Supabase endpoint invalid hai.") }
        var request = URLRequest(url: endpoint)
        request.httpMethod = method
        request.timeoutInterval = path.contains("/functions/v1/media") ? 70 : 35
        request.setValue(publishableKey, forHTTPHeaderField: "apikey")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        request.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw VexoraError.message("Supabase response invalid.") }
        let payload = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        guard (200..<300).contains(http.statusCode) else {
            let message = (payload["msg"] as? String)
                ?? (payload["message"] as? String)
                ?? (payload["error_description"] as? String)
                ?? (payload["error"] as? String)
                ?? "Request failed (\(http.statusCode))."
            throw VexoraError.message(message)
        }
        return payload
    }
}

private enum VexoraError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        if case .message(let text) = self { return text }
        return "Unknown VEXORA error."
    }
}

struct ChatLine: Identifiable {
    enum Role: String { case user, assistant }
    let id = UUID()
    let role: Role
    let text: String
}

private struct VexoraRootView: View {
    @EnvironmentObject private var model: VexoraAppModel

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Color(red: 0.025, green: 0.045, blue: 0.08).ignoresSafeArea()
                if model.session == nil {
                    signInView
                } else if geometry.size.width >= 760 {
                    HStack(spacing: 0) {
                        sidebar.frame(width: 260)
                        chatView.padding(.horizontal, 30).frame(maxWidth: 980)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    chatView.padding(.horizontal, 16)
                }
            }
        }
        .tint(Color(red: 0.42, green: 0.88, blue: 0.82))
    }

    private var sidebar: some View {
        VStack(alignment: .leading, spacing: 18) {
            Label("VEXORA AI", systemImage: "sparkles")
                .font(.system(size: 19, weight: .bold, design: .rounded))
            Text("UNIVERSAL ASSISTANT")
                .font(.caption2.weight(.semibold))
                .tracking(2)
                .foregroundStyle(.secondary)
            Divider().overlay(.white.opacity(0.12))
            Label("Assistant", systemImage: "bubble.left.and.bubble.right.fill")
                .foregroundStyle(Color.cyan)
            Spacer()
            Text("Same VEXORA account · shared cloud AI")
                .font(.caption)
                .foregroundStyle(.secondary)
            Button("Sign out", role: .destructive) { Task { await model.signOut() } }
        }
        .padding(24)
        .frame(maxHeight: .infinity)
        .background(Color.white.opacity(0.035))
    }

    private var signInView: some View {
        VStack(spacing: 18) {
            Image(systemName: "sparkles")
                .font(.system(size: 42, weight: .light))
                .foregroundStyle(.cyan)
            Text("VEXORA AI")
                .font(.system(size: 30, weight: .bold, design: .rounded))
            Text(model.isSignUp ? "Create your account" : "Sign in to continue")
                .foregroundStyle(.secondary)
            if !model.isConfigured {
                Text("Build configuration required: set VEXORA_SUPABASE_URL and VEXORA_SUPABASE_PUBLISHABLE_KEY.")
                    .font(.footnote)
                    .foregroundStyle(.orange)
                    .multilineTextAlignment(.center)
            }
            TextField("Email", text: $model.email)
                .textContentType(.emailAddress)
                .keyboardType(.emailAddress)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .textFieldStyle(.roundedBorder)
            SecureField("Password (minimum 8 characters)", text: $model.password)
                .textContentType(model.isSignUp ? .newPassword : .password)
                .textFieldStyle(.roundedBorder)
            Button {
                Task { await model.authenticate() }
            } label: {
                HStack {
                    if model.isBusy { ProgressView().tint(.black) }
                    Text(model.isSignUp ? "Create account" : "Sign in")
                        .fontWeight(.bold)
                }
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(Color(red: 0.42, green: 0.88, blue: 0.82))
                .foregroundStyle(.black)
                .clipShape(RoundedRectangle(cornerRadius: 14))
            }
            .disabled(model.isBusy || !model.isConfigured)
            Button(model.isSignUp ? "I already have an account" : "Create a new account") {
                model.isSignUp.toggle()
                model.status = ""
            }
            .font(.footnote)
            if !model.status.isEmpty { Text(model.status).font(.footnote).foregroundStyle(.secondary) }
        }
        .padding(26)
        .frame(maxWidth: 440)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var chatView: some View {
        VStack(spacing: 0) {
            HStack {
                VStack(alignment: .leading, spacing: 3) {
                    Text("VEXORA").font(.headline.weight(.bold))
                    Text("AI COMMAND CENTER").font(.system(size: 9, weight: .semibold)).tracking(2).foregroundStyle(.secondary)
                }
                Spacer()
                if model.session != nil {
                    Button { Task { await model.signOut() } } label: {
                        Image(systemName: "rectangle.portrait.and.arrow.right")
                    }
                    .accessibilityLabel("Sign out")
                }
            }
            .padding(.vertical, 16)
            Divider().overlay(.white.opacity(0.12))
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(spacing: 14) {
                        ForEach(model.messages) { line in
                            HStack {
                                if line.role == .assistant {
                                    bubble(line).frame(maxWidth: .infinity, alignment: .leading)
                                    Spacer(minLength: 24)
                                } else {
                                    Spacer(minLength: 24)
                                    bubble(line).frame(maxWidth: .infinity, alignment: .trailing)
                                }
                            }
                            .id(line.id)
                        }
                    }
                    .padding(.vertical, 18)
                }
                .onChange(of: model.messages.count) { _, _ in
                    if let last = model.messages.last { withAnimation { proxy.scrollTo(last.id, anchor: .bottom) } }
                }
            }
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Label("Create with VEXORA", systemImage: "sparkles").font(.subheadline.weight(.semibold))
                    Spacer()
                    if model.mediaBusy { ProgressView().controlSize(.small) }
                }
                TextField("Describe an image/video or enter text for voice…", text: $model.mediaPrompt, axis: .vertical)
                    .lineLimit(2...4).padding(11)
                    .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 12))
                HStack(spacing: 8) {
                    Button { Task { await model.generateImage() } } label: { Label("Image", systemImage: "photo").frame(maxWidth: .infinity, minHeight: 40) }
                        .buttonStyle(.borderedProminent)
                        .disabled(model.mediaBusy || model.mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    Button { Task { await model.startVideo() } } label: { Label("Video", systemImage: "video").frame(maxWidth: .infinity, minHeight: 40) }
                        .buttonStyle(.bordered)
                        .disabled(model.mediaBusy || model.mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    Button { Task { await model.generateVoice() } } label: { Label("Voice", systemImage: "waveform").frame(maxWidth: .infinity, minHeight: 40) }
                        .buttonStyle(.bordered)
                        .disabled(model.mediaBusy || model.mediaPrompt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                if !model.videoInteractionId.isEmpty {
                    Button { Task { await model.checkVideo() } } label: { Label("Check video status", systemImage: "arrow.clockwise") }
                        .disabled(model.mediaBusy || model.generatedVideoURL != nil)
                }
                if let bytes = model.generatedImageData, let image = UIImage(data: bytes) {
                    Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 260).clipShape(RoundedRectangle(cornerRadius: 14))
                    ShareLink(item: Image(uiImage: image), preview: SharePreview("VEXORA generated image")) { Label("Share image", systemImage: "square.and.arrow.up") }
                }
                if let url = model.generatedVideoURL {
                    ShareLink(item: url) { Label("Share or save video", systemImage: "square.and.arrow.up") }
                }
                if let url = model.generatedVoiceURL {
                    ShareLink(item: url) { Label("Share or save voice", systemImage: "square.and.arrow.up") }
                }
                if !model.mediaStatus.isEmpty { Text(model.mediaStatus).font(.caption).foregroundStyle(.secondary) }
            }
            .padding(12)
            .background(Color.white.opacity(0.045), in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(.white.opacity(0.08), lineWidth: 1))
            if !model.status.isEmpty {
                Text(model.status).font(.caption2).foregroundStyle(.secondary).frame(maxWidth: .infinity, alignment: .leading).padding(.bottom, 6)
            }
            HStack(alignment: .bottom, spacing: 10) {
                TextField("Ask VEXORA…", text: $model.input, axis: .vertical)
                    .lineLimit(1...5)
                    .padding(12)
                    .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 14))
                    .onSubmit { Task { await model.sendMessage() } }
                Button { Task { await model.sendMessage() } } label: {
                    Image(systemName: "arrow.up")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(.black)
                        .frame(width: 46, height: 46)
                        .background(Color(red: 0.42, green: 0.88, blue: 0.82), in: RoundedRectangle(cornerRadius: 14))
                }
                .disabled(model.isBusy || model.input.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                .accessibilityLabel("Send message")
            }
            .padding(.vertical, 12)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func bubble(_ line: ChatLine) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(line.role == .user ? "YOU" : "VEXORA")
                .font(.system(size: 9, weight: .bold))
                .tracking(1.5)
                .foregroundStyle(line.role == .user ? .cyan : .mint)
            Text(line.text)
                .font(.system(size: 15))
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(14)
        .background(line.role == .user ? Color.blue.opacity(0.18) : Color.white.opacity(0.06),
                    in: RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(.white.opacity(0.08), lineWidth: 1))
    }
}
