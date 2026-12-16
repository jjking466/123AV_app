import WebKit
import SwiftUI

/// 外部站点原生页：分类 chips（原站分类 + 运行时导航提取）+ 镜像 chips +
/// 视频网格分页 + 搜索；WebView 站隐藏提取，失败回退网页版。与安卓一致。
struct ExtSiteView: View {
    let config: ExtSiteConfig

    @EnvironmentObject private var searchHistory: SearchHistoryStore

    @State private var category: ExtCategory
    @State private var navCategories: [ExtCategory] = []
    @State private var videos: [VideoItem] = []
    @State private var page = 1
    @State private var totalPages = 1
    @State private var isLoading = false
    @State private var isLoadingMore = false
    @State private var errorMessage: String?
    @State private var searchKeyword: String?
    @State private var searchText = ""
    @State private var showSearch = false
    @State private var showWebFallback = false
    @State private var mirrorTick = 0

    init(config: ExtSiteConfig, initialCategory: ExtCategory? = nil) {
        self.config = config
        _category = State(initialValue: initialCategory ?? config.categories[0])
    }

    /// 「全部」永远第一，运行时导航分类与配置分类合并去重。
    private var displayCategories: [ExtCategory] {
        var seen = Set<String>()
        return ([config.categories[0]] + navCategories + Array(config.categories.dropFirst()))
            .filter { seen.insert($0.path).inserted }
    }

    private var currentUrl: String {
        ExtAPI.listUrl(config, category: category, keyword: searchKeyword, page: page)
    }

    var body: some View {
        VStack(spacing: 0) {
            categoryChips
            if !config.mirrors.isEmpty {
                mirrorChips
            }
            if showSearch {
                searchBar
            }
            content
        }
        .glassPageBackground()
        .navigationTitle(config.displayName)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 14) {
                    if !config.loginUrl.isEmpty {
                        NavigationLink(destination: WebPageView(
                            title: "\(config.displayName) 登录", url: config.loginUrl)) {
                            Image(systemName: "person.crop.circle")
                        }
                        .accessibilityLabel("官网账号登录")
                    }
                    Button {
                        showSearch.toggle()
                    } label: {
                        Image(systemName: "magnifyingglass")
                    }
                    .accessibilityLabel("搜索")
                    Button {
                        showWebFallback = true
                    } label: {
                        Image(systemName: "safari")
                    }
                    .accessibilityLabel("网页版")
                }
            }
        }
        .sheet(isPresented: $showWebFallback) {
            NavigationStack {
                WebPageView(title: config.displayName, url: currentUrl)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { showWebFallback = false }
                        }
                    }
            }
        }
        .task(id: "\(config.siteId)|\(category.path)|\(searchKeyword ?? "")|\(mirrorTick)") {
            await load(reset: true)
        }
    }

    private var categoryChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            GlassGroup(spacing: 16) {
                HStack(spacing: 10) {
                    ForEach(displayCategories) { cat in
                        Button(cat.name) {
                            searchKeyword = nil
                            category = cat
                        }
                        .font(.subheadline)
                        .fontWeight(category.path == cat.path && searchKeyword == nil
                                    ? .semibold : .regular)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 9)
                        .foregroundColor(category.path == cat.path && searchKeyword == nil
                                         ? .white : .primary)
                        .glassCapsule(
                            tint: category.path == cat.path && searchKeyword == nil
                                ? Color.accentColor : nil,
                            interactive: true)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
            }
        }
    }

    /// 备用地址 chips：主站 + 已知镜像，手动切换（失败也会自动轮换）。
    private var mirrorChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Text("备用地址")
                    .font(.footnote)
                    .foregroundColor(.secondary)
                ForEach([config.baseUrl] + config.mirrors, id: \.self) { base in
                    let selected = (ExtAPI.mirrorOverride[config.siteId] ?? config.baseUrl) == base
                    Button(URL(string: base)?.host ?? base) {
                        var override = ExtAPI.mirrorOverride
                        if base == config.baseUrl {
                            override.removeValue(forKey: config.siteId)
                        } else {
                            override[config.siteId] = base
                        }
                        ExtAPI.mirrorOverride = override
                        mirrorTick += 1
                    }
                    .font(.footnote)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .foregroundColor(selected ? .white : .primary)
                    .glassCapsule(tint: selected ? Color.accentColor : nil, interactive: true)
                }
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 8)
        }
    }

    private var searchBar: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                TextField("搜索 \(config.displayName)", text: $searchText)
                    .textFieldStyle(.roundedBorder)
                    .submitLabel(.search)
                    .onSubmit { submitSearch(searchText) }
                Button("搜索") { submitSearch(searchText) }
                    .glassButton(prominent: true)
            }
            if !searchHistory.items.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(searchHistory.items, id: \.self) { keyword in
                            Button(keyword) {
                                searchText = keyword
                                submitSearch(keyword)
                            }
                            .font(.footnote)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .glassCapsule(interactive: true)
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
    }

    private func submitSearch(_ text: String) {
        let keyword = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !keyword.isEmpty else { return }
        searchHistory.add(keyword)
        searchKeyword = keyword
    }

    @ViewBuilder
    private var content: some View {
        ScrollView {
            if isLoading && videos.isEmpty {
                VStack(spacing: 12) {
                    ProgressView()
                    Text(config.useWebViewExtract
                         ? "正在通过站点验证并加载…" : "正在加载…")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 80)
            } else if videos.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "play.rectangle")
                        .font(.system(size: 44))
                        .foregroundColor(.secondary)
                    Text(errorMessage ?? "未获取到内容")
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                    HStack(spacing: 12) {
                        Button("重试") { Task { await load(reset: true) } }
                            .glassButton(prominent: true)
                        Button("网页版") { showWebFallback = true }
                            .glassButton()
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 80)
                .padding(.horizontal, 24)
            } else {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 12)], spacing: 16) {
                    ForEach(videos) { item in
                        NavigationLink(destination: ExtDetailView(item: item, config: config)) {
                            VideoCardView(item: item)
                        }
                        .buttonStyle(.plain)
                        .onAppear { loadMoreIfNeeded(item) }
                    }
                }
                .padding(12)
                if isLoadingMore {
                    ProgressView().padding(.vertical, 16)
                } else if page >= totalPages {
                    Text("已经到底了")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .padding(.vertical, 16)
                }
            }
        }
        .refreshable { await load(reset: true) }
    }

    private func loadMoreIfNeeded(_ item: VideoItem) {
        guard page < totalPages, !isLoading, !isLoadingMore,
              let index = videos.firstIndex(where: { $0.id == item.id }),
              index >= videos.count - 4
        else { return }
        Task { await load(reset: false) }
    }

    private func load(reset: Bool) async {
        if reset {
            guard !isLoading else { return }
            isLoading = true
            page = 1
        } else {
            guard !isLoading, !isLoadingMore, page < totalPages else { return }
            isLoadingMore = true
        }
        defer {
            isLoading = false
            isLoadingMore = false
        }
        let targetPage = reset ? 1 : page + 1
        let url = ExtAPI.listUrl(
            config, category: category, keyword: searchKeyword, page: targetPage)
        let result = await fetchList(url: url)
        guard let result = result else {
            if videos.isEmpty || reset {
                videos = []
                errorMessage = "原生列表加载失败（站点验证未通过或结构变化），可切换网页版浏览"
            }
            return
        }
        page = targetPage
        totalPages = result.maxPage <= targetPage && result.videos.count >= 12
            ? targetPage + 1 : max(result.maxPage, targetPage)
        if reset {
            videos = result.videos
        } else {
            let known = Set(videos.map { $0.id })
            videos.append(contentsOf: result.videos.filter { !known.contains($0.id) })
        }
        errorMessage = videos.isEmpty ? "未获取到内容，可切换网页版浏览" : nil
    }

    private func fetchList(url: String) async -> (videos: [VideoItem], maxPage: Int)? {
        if config.kind == .helloav {
            return await ExtAPI.parseHelloAvList(url: url, config: config)
        }
        if config.useWebViewExtract {
            guard let json = await WebExtractor.shared.extract(
                url: url, js: WebExtractJS.listJS(config: config)),
                  let data = json.data(using: .utf8),
                  let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
                  let items = obj["items"] as? [[String: Any]]
            else { return nil }
            if let cats = obj["cats"] as? [[String: Any]], cats.count >= 3 {
                navCategories = cats.compactMap { entry in
                    guard let name = entry["name"] as? String,
                          let path = entry["path"] as? String,
                          !name.isEmpty, !path.isEmpty
                    else { return nil }
                    return ExtCategory(name: name, path: path)
                }
            }
            let list: [VideoItem] = items.compactMap { entry in
                guard let code = entry["code"] as? String, !code.isEmpty else { return nil }
                let thumb = entry["thumb"] as? String
                return VideoItem(
                    id: "\(config.siteId):\(code)",
                    title: (entry["title"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? code,
                    duration: entry["duration"] as? String ?? "",
                    coverURL: (thumb?.isEmpty == false) ? thumb : nil,
                    siteId: config.siteId)
            }
            return (list, (obj["maxPage"] as? NSNumber)?.intValue ?? 1)
        }
        guard let html = await ExtAPI.fetch(url) else { return nil }
        let extracted = ExtAPI.extractNavCategories(html, config: config)
        if extracted.count >= 3 { navCategories = extracted }
        switch config.kind {
        case .aplovesoon:
            return ExtAPI.parseAplovesoonList(html, siteId: config.siteId)
        case .hohoj:
            return ExtAPI.parseHohojList(html, siteId: config.siteId)
        default:
            return ExtAPI.parseGenericList(html, config: config)
        }
    }
}

/// 网页版回退（WKWebView 真实页面，Cookie 持久化，LegsJapan 官网登录同此）。
struct WebPageView: UIViewRepresentable {
    let title: String
    let url: String

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let view = WKWebView(frame: .zero, configuration: config)
        view.customUserAgent = ExtAPI.ua
        if let target = URL(string: url.replacingOccurrences(of: " ", with: "%20")) {
            view.load(URLRequest(url: target))
        }
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
