import PhotosUI
import SwiftUI
import UIKit

/// 我的页：离线账号、外观（背景/模糊/全屏）、可用性检测、关于。
struct ProfileView: View {
    @EnvironmentObject private var account: AccountStore
    @EnvironmentObject private var favorites: FavoritesStore
    @EnvironmentObject private var background: BackgroundStore
    @EnvironmentObject private var display: DisplayStore

    @State private var username = ""
    @State private var password = ""
    @State private var authError: String?
    @State private var photoItem: PhotosPickerItem?
    @State private var latencyResults: [String: Int] = [:]
    @State private var isTesting = false
    @ObservedObject private var appLog = AppLog.shared
    @State private var diagSummary: String?
    @State private var isDiagnosing = false
    @State private var proxyEnabled = ProxyStore.enabled
    @State private var proxyHost = ProxyStore.host
    @State private var proxyPort = ProxyStore.port > 0 ? String(ProxyStore.port) : ""

    var body: some View {
        VStack(spacing: 0) {
            AndroidHeader(titleMain: "我", titleAccent: "的") { EmptyView() }
            ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                accountSection
                appearanceSection
                availabilitySection
                logSection
                aboutSection
            }
            .padding(16)
            Spacer().frame(height: 96)
            }
        }
        .glassPageBackground()
        .navigationTitle("我的")
        .onChange(of: photoItem) { item in
            Task {
                if let data = try? await item?.loadTransferable(type: Data.self),
                   let image = UIImage(data: data) {
                    background.setImage(image)
                }
            }
        }
    }

    // MARK: - 离线账号

    private var accountSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            AndroidSectionHeader(title: "离线账号", subtitle: "离线账号，数据仅保存在本机")
            if let user = account.currentUser {
                HStack {
                    Image(systemName: "person.crop.circle.fill")
                        .font(.title2)
                        .foregroundColor(.accentColor)
                    Text(user)
                        .fontWeight(.semibold)
                    Spacer()
                    Button("退出登录") {
                        account.logout()
                        favorites.account = nil
                    }
                    .glassButton()
                }
                Text("收藏按账号隔离保存在本机，无找回密码，请牢记。")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            } else {
                TextField("用户名（2-20 位）", text: $username)
                    .textFieldStyle(.roundedBorder)
                    .autocapitalization(.none)
                SecureField("密码（6-30 位）", text: $password)
                    .textFieldStyle(.roundedBorder)
                if let authError = authError {
                    Text(authError)
                        .font(.footnote)
                        .foregroundColor(.red)
                }
                HStack(spacing: 12) {
                    Button("登录") {
                        authError = account.verifyAndLogin(
                            username: username, password: password)
                        if authError == nil { favorites.account = account.currentUser }
                    }
                    .glassButton(prominent: true)
                    Button("注册并登录") {
                        authError = account.register(username: username, password: password)
                        if authError == nil { favorites.account = account.currentUser }
                    }
                    .glassButton()
                }
                Text("离线账号仅保存在本机，访客收藏登录后自动合并。")
                    .font(.footnote)
                    .foregroundColor(.secondary)
            }
        }
        .padding(18)
        .glassCard(cornerRadius: 24)
    }

    // MARK: - 外观

    private var appearanceSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            AndroidSectionHeader(title: "外观", subtitle: "自定义背景、玻璃模糊与全屏")
            Picker("背景", selection: $background.mode) {
                ForEach(BackgroundMode.allCases, id: \.self) { mode in
                    Text(mode.label).tag(mode)
                }
            }
            .pickerStyle(.segmented)

            if background.mode == .flow {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(BackgroundStore.presets) { preset in
                            Button(preset.name) {
                                background.presetName = preset.name
                                background.useCustomColors = false
                            }
                            .font(.subheadline)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 9)
                            .foregroundColor(
                                !background.useCustomColors
                                    && background.presetName == preset.name
                                    ? .white : .primary)
                            .glassCapsule(
                                tint: !background.useCustomColors
                                    && background.presetName == preset.name
                                    ? Color.accentColor : nil,
                                interactive: true)
                        }
                    }
                }
                Toggle("自选 3 色", isOn: $background.useCustomColors)
                if background.useCustomColors {
                    HStack(spacing: 16) {
                        ForEach(0..<3, id: \.self) { index in
                            ColorPicker("", selection: Binding(
                                get: { background.customColors[index] },
                                set: { background.customColors[index] = $0 }
                            ))
                            .labelsHidden()
                        }
                    }
                }
            }

            if background.mode == .image {
                PhotosPicker(selection: $photoItem, matching: .images) {
                    Label("选择背景图片", systemImage: "photo")
                }
                .glassButton()
            }

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("玻璃模糊")
                    Spacer()
                    Text("\(Int(background.blur))")
                        .foregroundColor(.secondary)
                }
                Slider(value: $background.blur, in: 0...30, step: 1)
            }

            Toggle("沉浸式全屏（隐藏状态栏）", isOn: $display.immersiveFullscreen)
        }
        .padding(18)
        .glassCard(cornerRadius: 24)
    }

    // MARK: - 可用性检测

    private var availabilitySection: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("可用性检测")
                    .font(.headline)
                Spacer()
                Button(isTesting ? "测试中…" : "开始测试") {
                    Task { await runTests() }
                }
                .glassButton(prominent: true)
                .disabled(isTesting)
            }
            Text("点右侧 Safari 图标可用 iPhone Safari 打开站点测试：Safari 能开而 App 不能，多为代理规则未包含 App 流量；Safari 也打不开则是网络/代理本身问题。")
                .font(.footnote)
                .foregroundColor(.secondary)
            ForEach(SiteCatalog.all) { site in
                HStack {
                    Text(site.displayName)
                    Spacer()
                    Button {
                        openInSafari(site)
                    } label: {
                        Image(systemName: "safari")
                    }
                    .buttonStyle(.plain)
                    .foregroundColor(.accentColor)
                    if let ms = latencyResults[site.siteId] {
                        Text(ms < 0 ? "连接失败" : "\(ms)ms")
                            .font(.footnote)
                            .fontWeight(.semibold)
                            .foregroundColor(ms < 0 ? .red : (ms < 800 ? .green : .orange))
                    } else {
                        Text("未测试")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }
                }
            }
        }
        .padding(18)
        .glassCard(cornerRadius: 24)
    }

    private func runTests() async {
        guard !isTesting else { return }
        isTesting = true
        defer { isTesting = false }
        // 分批探测（每批 6 站）：35 站全并发在蜂窝网络下互相挤占，
        // 旧实现全部超时误报连接失败。任意 HTTP 响应（含 CF 403）算连通。
        let sites = SiteCatalog.all
        var index = 0
        while index < sites.count {
            let batch = Array(sites[index..<min(index + 6, sites.count)])
            await withTaskGroup(of: (String, Int).self) { group in
                for site in batch {
                    group.addTask {
                        let url = site.kind == .main123
                            ? "https://123av.com/cn" : site.baseUrl + "/"
                        return (site.siteId, await ExtAPI.probe(url) ?? -1)
                    }
                }
                for await (siteId, ms) in group {
                    latencyResults[siteId] = ms
                }
            }
            index += batch.count
        }
    }

    // MARK: - 运行日志与网络诊断

    private var logSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            AndroidSectionHeader(title: "运行日志", subtitle: "所有错误信息都在日志里记录")
            HStack {
                Text("日志 \(appLog.entries.count) 条，警告/错误 \(appLog.errorCount) 条")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                Spacer()
                NavigationLink("查看日志") { LogView() }
                    .glassButton(prominent: true)
            }
            HStack(spacing: 10) {
                Button(isDiagnosing ? "诊断中…" : "一键网络诊断") {
                    Task { await runDiagnostics() }
                }
                .glassButton()
                .disabled(isDiagnosing)
                Button("Safari 测试 123AV") {
                    if let url = URL(string: "https://123av.com/cn") {
                        AppLog.info("Safari", "用 Safari 打开 \(url.absoluteString)")
                        UIApplication.shared.open(url)
                    }
                }
                .glassButton()
            }
            if let diagSummary = diagSummary {
                Text(diagSummary)
                    .font(.footnote)
                    .foregroundColor(.secondary)
                    .textSelection(.enabled)
            }
            Divider()
            Toggle("手动代理（代理 App 未全局接管时）", isOn: $proxyEnabled)
            if proxyEnabled {
                HStack(spacing: 10) {
                    TextField("主机", text: $proxyHost)
                        .textFieldStyle(.roundedBorder)
                        .autocapitalization(.none)
                    TextField("端口", text: $proxyPort)
                        .textFieldStyle(.roundedBorder)
                        .keyboardType(.numberPad)
                    Button("应用") { applyProxy() }
                        .glassButton(prominent: true)
                }
            }
            Text("当前代理：\(ProxyStore.summary)。直连失败时 App 会自动探测本机常见代理端口并启用。")
                .font(.footnote)
                .foregroundColor(.secondary)
        }
        .padding(18)
        .glassCard(cornerRadius: 24)
        .onChange(of: proxyEnabled) { enabled in
            if !enabled { ProxyStore.disable() }
        }
    }

    private func applyProxy() {
        guard let port = Int(proxyPort), (1...65535).contains(port) else {
            AppLog.warn("Proxy", "手动代理端口无效 \(proxyPort)")
            return
        }
        ProxyStore.enable(host: proxyHost.isEmpty ? "127.0.0.1" : proxyHost, port: port)
    }

    private func runDiagnostics() async {
        guard !isDiagnosing else { return }
        isDiagnosing = true
        defer { isDiagnosing = false }
        diagSummary = await NetDiag.runDiagnostics()
        proxyEnabled = ProxyStore.enabled
        proxyHost = ProxyStore.host
        proxyPort = ProxyStore.port > 0 ? String(ProxyStore.port) : ""
    }

    private func openInSafari(_ site: ExtSiteConfig) {
        let urlString = site.kind == .main123 ? "https://123av.com/cn" : site.baseUrl + "/"
        guard let url = URL(string: urlString) else { return }
        AppLog.info("Safari", "用 Safari 打开 \(site.displayName) \(urlString)")
        UIApplication.shared.open(url)
    }

    private var aboutSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            AndroidSectionHeader(title: "关于")
            HStack {
                Text("版本")
                Spacer()
                Text("1.1.8（日志版）")
                    .foregroundColor(.secondary)
            }
            HStack {
                Text("站点")
                Spacer()
                Text("\(SiteCatalog.all.count) 个")
                    .foregroundColor(.secondary)
            }
            Text("123AV iOS 版（SwiftUI + Liquid Glass），与安卓功能同步（35 站）。本应用与各站点及其关联方无任何隶属、合作或授权关系；内容来自第三方站点，账号与收藏仅保存在本机。")
                .font(.footnote)
                .foregroundColor(.secondary)
        }
        .padding(18)
        .glassCard(cornerRadius: 24)
    }
}
