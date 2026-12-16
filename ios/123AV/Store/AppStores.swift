import CommonCrypto
import Foundation
import SwiftUI

// MARK: - 站点选择（置顶/隐藏，与安卓 SiteManager 一致）

@MainActor
final class SiteStore: ObservableObject {
    @Published var selectedSiteId: String {
        didSet { UserDefaults.standard.set(selectedSiteId, forKey: "site.selected") }
    }
    @Published private(set) var pinned: Set<String>
    @Published private(set) var hidden: Set<String>

    init() {
        // 默认站必须是 123AV：无保存值/保存值已失效时回退 123av_com；
        // 1.1.6 一次性重置旧版保存的站点（真机曾停在 AVPorn 且列表失败），
        // 之后用户手动切换的站点正常持久化。
        let resetKey = "site.selected.reset.v116"
        if !UserDefaults.standard.bool(forKey: resetKey) {
            UserDefaults.standard.set(true, forKey: resetKey)
            UserDefaults.standard.set("123av_com", forKey: "site.selected")
        }
        let saved = UserDefaults.standard.string(forKey: "site.selected") ?? "123av_com"
        selectedSiteId = SiteCatalog.all.contains { $0.siteId == saved } ? saved : "123av_com"
        pinned = Set(UserDefaults.standard.stringArray(forKey: "site.pinned") ?? [])
        hidden = Set(UserDefaults.standard.stringArray(forKey: "site.hidden") ?? [])
    }

    var current: ExtSiteConfig { SiteCatalog.config(for: selectedSiteId) }

    /// 展示顺序：置顶在前，其余按目录顺序；隐藏的不展示（当前站除外）。
    var visibleSites: [ExtSiteConfig] {
        let visible = SiteCatalog.all.filter {
            !hidden.contains($0.siteId) || $0.siteId == selectedSiteId
        }
        return visible.filter { pinned.contains($0.siteId) }
            + visible.filter { !pinned.contains($0.siteId) }
    }

    func togglePinned(_ siteId: String) {
        if pinned.contains(siteId) { pinned.remove(siteId) } else { pinned.insert(siteId) }
        UserDefaults.standard.set(Array(pinned), forKey: "site.pinned")
    }

    func toggleHidden(_ siteId: String) {
        if hidden.contains(siteId) { hidden.remove(siteId) } else { hidden.insert(siteId) }
        UserDefaults.standard.set(Array(hidden), forKey: "site.hidden")
    }
}

// MARK: - 背景（流动颜色/自定义图片/默认渐变 + 玻璃模糊，与安卓一致）

enum BackgroundMode: String, CaseIterable {
    case flow, image, gradient
    var label: String {
        switch self {
        case .flow: return "流动颜色"
        case .image: return "自定义图片"
        case .gradient: return "默认渐变"
        }
    }
}

struct FlowPreset: Identifiable {
    var name: String
    var colors: [Color]
    var id: String { name }
}

@MainActor
final class BackgroundStore: ObservableObject {
    static let presets: [FlowPreset] = [
        FlowPreset(name: "粉樱", colors: [
            Color(red: 0.98, green: 0.55, blue: 0.70),
            Color(red: 0.85, green: 0.45, blue: 0.85),
            Color(red: 1.00, green: 0.75, blue: 0.60)]),
        FlowPreset(name: "紫梦", colors: [
            Color(red: 0.55, green: 0.40, blue: 0.95),
            Color(red: 0.35, green: 0.30, blue: 0.85),
            Color(red: 0.85, green: 0.45, blue: 0.90)]),
        FlowPreset(name: "海蓝", colors: [
            Color(red: 0.25, green: 0.60, blue: 0.95),
            Color(red: 0.20, green: 0.80, blue: 0.85),
            Color(red: 0.45, green: 0.45, blue: 0.95)]),
        FlowPreset(name: "蜜桃", colors: [
            Color(red: 1.00, green: 0.65, blue: 0.45),
            Color(red: 0.98, green: 0.55, blue: 0.60),
            Color(red: 1.00, green: 0.85, blue: 0.55)]),
        FlowPreset(name: "薄荷", colors: [
            Color(red: 0.45, green: 0.90, blue: 0.70),
            Color(red: 0.40, green: 0.85, blue: 0.90),
            Color(red: 0.70, green: 0.95, blue: 0.60)])
    ]

    @Published var mode: BackgroundMode {
        didSet { UserDefaults.standard.set(mode.rawValue, forKey: "bg.mode") }
    }
    @Published var presetName: String {
        didSet { UserDefaults.standard.set(presetName, forKey: "bg.preset") }
    }
    @Published var customColors: [Color] {
        didSet {
            let hexes = customColors.map { $0.hexString }
            UserDefaults.standard.set(hexes, forKey: "bg.customColors")
        }
    }
    @Published var useCustomColors: Bool {
        didSet { UserDefaults.standard.set(useCustomColors, forKey: "bg.useCustom") }
    }
    /// 玻璃模糊强度 0-30（与安卓滑杆一致）。
    @Published var blur: Double {
        didSet { UserDefaults.standard.set(blur, forKey: "bg.blur") }
    }
    @Published var image: UIImage?

    private var imageURL: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("background.jpg")
    }

    init() {
        mode = BackgroundMode(rawValue: UserDefaults.standard.string(forKey: "bg.mode") ?? "")
            ?? .flow
        presetName = UserDefaults.standard.string(forKey: "bg.preset") ?? "粉樱"
        let hexes = UserDefaults.standard.stringArray(forKey: "bg.customColors") ?? []
        customColors = hexes.count == 3 ? hexes.map { Color(hex: $0) } : Self.presets[0].colors
        useCustomColors = UserDefaults.standard.bool(forKey: "bg.useCustom")
        let savedBlur = UserDefaults.standard.object(forKey: "bg.blur") as? Double
        blur = savedBlur ?? 12
        if let data = try? Data(contentsOf: imageURL) {
            image = UIImage(data: data)
        }
    }

    var flowColors: [Color] {
        if useCustomColors { return customColors }
        return Self.presets.first { $0.name == presetName }?.colors ?? Self.presets[0].colors
    }

    func setImage(_ newImage: UIImage) {
        image = newImage
        if let data = newImage.jpegData(compressionQuality: 0.85) {
            try? data.write(to: imageURL)
        }
        mode = .image
    }
}

extension Color {
    init(hex: String) {
        var value: UInt64 = 0
        Scanner(string: hex.replacingOccurrences(of: "#", with: "")).scanHexInt64(&value)
        self.init(
            red: Double((value >> 16) & 0xFF) / 255,
            green: Double((value >> 8) & 0xFF) / 255,
            blue: Double(value & 0xFF) / 255)
    }

    var hexString: String {
        let uiColor = UIColor(self)
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        uiColor.getRed(&r, green: &g, blue: &b, alpha: &a)
        return String(format: "#%02X%02X%02X",
                      Int(r * 255), Int(g * 255), Int(b * 255))
    }
}

// MARK: - 离线账号（PBKDF2，与安卓 OfflineAccountManager 一致）

struct OfflineAccount: Codable {
    var username: String
    var saltBase64: String
    var hashBase64: String
}

@MainActor
final class AccountStore: ObservableObject {
    @Published private(set) var currentUser: String?

    private var accounts: [OfflineAccount] {
        get {
            guard let data = UserDefaults.standard.data(forKey: "offline.accounts"),
                  let decoded = try? JSONDecoder().decode([OfflineAccount].self, from: data)
            else { return [] }
            return decoded
        }
        set {
            if let data = try? JSONEncoder().encode(newValue) {
                UserDefaults.standard.set(data, forKey: "offline.accounts")
            }
        }
    }

    init() {
        currentUser = UserDefaults.standard.string(forKey: "offline.currentUser")
    }

    private func pbkdf2(password: String, salt: Data) -> Data {
        var derived = [UInt8](repeating: 0, count: 32)
        let passwordBytes = Array(password.utf8)
        _ = salt.withUnsafeBytes { saltPtr in
            CCKeyDerivationPBKDF(
                CCPBKDFAlgorithm(kCCPBKDF2),
                passwordBytes.map { Int8(bitPattern: $0) }, passwordBytes.count,
                saltPtr.baseAddress?.assumingMemoryBound(to: UInt8.self), salt.count,
                CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 100_000,
                &derived, derived.count)
        }
        return Data(derived)
    }

    /// 注册并自动登录；返回错误文案，nil 为成功。
    func register(username: String, password: String) -> String? {
        let name = username.trimmingCharacters(in: .whitespaces)
        guard (2...20).contains(name.count) else { return "用户名需 2-20 位" }
        guard (6...30).contains(password.count) else { return "密码需 6-30 位" }
        guard !accounts.contains(where: { $0.username == name }) else { return "用户名已被注册" }
        var salt = Data(count: 16)
        _ = salt.withUnsafeMutableBytes {
            SecRandomCopyBytes(kSecRandomDefault, 16, $0.baseAddress!)
        }
        let hash = pbkdf2(password: password, salt: salt)
        accounts.append(OfflineAccount(
            username: name,
            saltBase64: salt.base64EncodedString(),
            hashBase64: hash.base64EncodedString()))
        login(username: name)
        return nil
    }

    func verifyAndLogin(username: String, password: String) -> String? {
        let name = username.trimmingCharacters(in: .whitespaces)
        guard let account = accounts.first(where: { $0.username == name }),
              let salt = Data(base64Encoded: account.saltBase64)
        else { return "账号不存在" }
        let hash = pbkdf2(password: password, salt: salt)
        guard hash.base64EncodedString() == account.hashBase64 else { return "密码不正确" }
        login(username: name)
        return nil
    }

    private func login(username: String) {
        currentUser = username
        UserDefaults.standard.set(username, forKey: "offline.currentUser")
    }

    func logout() {
        currentUser = nil
        UserDefaults.standard.removeObject(forKey: "offline.currentUser")
    }
}

// MARK: - 搜索历史（无上限，与安卓一致）

@MainActor
final class SearchHistoryStore: ObservableObject {
    @Published private(set) var items: [String] = []

    init() {
        items = UserDefaults.standard.stringArray(forKey: "search.history") ?? []
    }

    func add(_ keyword: String) {
        let value = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return }
        items.removeAll { $0 == value }
        items.insert(value, at: 0)
        UserDefaults.standard.set(items, forKey: "search.history")
    }

    func remove(_ keyword: String) {
        items.removeAll { $0 == keyword }
        UserDefaults.standard.set(items, forKey: "search.history")
    }

    func clear() {
        items = []
        UserDefaults.standard.removeObject(forKey: "search.history")
    }
}

// MARK: - 显示设置（沉浸式全屏）

@MainActor
final class DisplayStore: ObservableObject {
    @Published var immersiveFullscreen: Bool {
        didSet { UserDefaults.standard.set(immersiveFullscreen, forKey: "display.immersive") }
    }

    init() {
        immersiveFullscreen = UserDefaults.standard.bool(forKey: "display.immersive")
    }
}
