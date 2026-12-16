import SwiftUI

/// 外部站详情 + 播放：多播放源选择、失败自动换源/跨源、磁力链接、
/// 写真图集、网页版回退。与安卓 v1.1.4 一致。
struct ExtDetailView: View {
    let item: VideoItem
    let config: ExtSiteConfig

    @EnvironmentObject private var favorites: FavoritesStore

    @State private var detail: ExtDetail?
    @State private var streamURL: String?
    @State private var streamReferer: String = ""
    @State private var currentSource: StreamSource?
    @State private var triedSources: Set<String> = []
    @State private var isLoading = false
    @State private var statusText: String?
    @State private var errorMessage: String?
    @State private var showWebFallback = false
    @State private var galleryIndex: Int?

    private var detailUrl: String {
        ExtAPI.detailUrl(config, rawId: item.rawId)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                playerArea
                VStack(alignment: .leading, spacing: 12) {
                    Text(detail?.title ?? item.title)
                        .font(.system(size: 17, weight: .bold))
                    if let statusText = statusText {
                        Text(statusText)
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }
                    if let sources = detail?.sources, !sources.isEmpty {
                        sourcePicker(sources)
                    }
                    if let detail = detail {
                        if !detail.genres.isEmpty {
                            chipRow(label: "类别", names: detail.genres)
                        }
                        if !detail.infoText.isEmpty {
                            Text(detail.infoText)
                                .font(.footnote)
                                .foregroundColor(.secondary)
                        }
                        if !detail.magnets.isEmpty {
                            magnetSection(detail.magnets)
                        }
                        if !detail.images.isEmpty {
                            gallerySection(detail.images)
                        }
                    } else if isLoading {
                        ProgressView()
                    }
                    if let errorMessage = errorMessage {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(errorMessage).foregroundColor(.red)
                            HStack(spacing: 12) {
                                Button("重试") { Task { await loadDetail() } }
                                    .glassButton(prominent: true)
                                Button("网页版打开") { showWebFallback = true }
                                    .glassButton()
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 96)
            }
        }
        .glassPageBackground()
        .navigationTitle("详情")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 14) {
                    Button { showWebFallback = true } label: {
                        Image(systemName: "safari")
                    }
                    .accessibilityLabel("网页版")
                    Button { favorites.toggle(item) } label: {
                        Image(systemName: favorites.contains(item) ? "heart.fill" : "heart")
                            .foregroundColor(favorites.contains(item) ? .red : .primary)
                    }
                    .accessibilityLabel(favorites.contains(item) ? "取消收藏" : "收藏")
                }
            }
        }
        .sheet(isPresented: $showWebFallback) {
            NavigationStack {
                WebPageView(title: config.displayName, url: detailUrl)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { showWebFallback = false }
                        }
                    }
            }
        }
        .fullScreenCover(item: Binding(
            get: { galleryIndex.map { GallerySelection(index: $0) } },
            set: { galleryIndex = $0?.index }
        )) { selection in
            GalleryView(images: detail?.images ?? [], initialIndex: selection.index)
        }
        .task {
            if detail == nil { await loadDetail() }
        }
    }

    private struct GallerySelection: Identifiable {
        var index: Int
        var id: Int { index }
    }

    @ViewBuilder
    private var playerArea: some View {
        ZStack {
            if let streamURL = streamURL {
                StreamPlayerView(streamURL: streamURL, referer: streamReferer) {
                    Task { await handlePlaybackFailure() }
                }
            } else if isLoading {
                BlurredCoverLoadingView(
                    coverURL: detail?.cover ?? item.coverURL,
                    text: statusText ?? "正在获取播放地址…")
            } else {
                ZStack {
                    Color.black
                    Image(systemName: "play.circle")
                        .font(.system(size: 44))
                        .foregroundColor(.white.opacity(0.8))
                }
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .frame(maxWidth: .infinity)
    }

    private func sourcePicker(_ sources: [StreamSource]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("播放源")
                .font(.subheadline)
                .foregroundColor(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                GlassGroup(spacing: 16) {
                    HStack(spacing: 10) {
                        ForEach(sources) { source in
                            Button(source.name) {
                                Task { await playSource(source) }
                            }
                            .font(.subheadline)
                            .fontWeight(currentSource?.embedUrl == source.embedUrl
                                        ? .semibold : .regular)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 9)
                            .foregroundColor(currentSource?.embedUrl == source.embedUrl
                                             ? .white : .primary)
                            .glassCapsule(
                                tint: currentSource?.embedUrl == source.embedUrl
                                    ? Color.accentColor : nil,
                                interactive: true)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }

    private func chipRow(label: String, names: [String]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.subheadline)
                .foregroundColor(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(names, id: \.self) { name in
                        Text(name)
                            .font(.footnote)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 7)
                            .glassCapsule()
                    }
                }
            }
        }
    }

    private func magnetSection(_ magnets: [MagnetItem]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("磁力/下载链接")
                .font(.subheadline)
                .foregroundColor(.secondary)
            ForEach(magnets) { magnet in
                Button {
                    UIPasteboard.general.string = magnet.uri
                    statusText = "链接已复制"
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(magnet.name)
                                .font(.footnote)
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)
                            if !magnet.meta.isEmpty {
                                Text(magnet.meta)
                                    .font(.caption2)
                                    .foregroundColor(.secondary)
                            }
                        }
                        Spacer()
                        Image(systemName: "doc.on.doc")
                            .font(.footnote)
                            .foregroundColor(.secondary)
                    }
                    .padding(12)
                    .glassCard(cornerRadius: 16)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func gallerySection(_ images: [String]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("写真图集（\(images.count) 张）")
                .font(.subheadline)
                .foregroundColor(.secondary)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 8)], spacing: 8) {
                ForEach(Array(images.enumerated()), id: \.offset) { index, url in
                    Button {
                        galleryIndex = index
                    } label: {
                        AsyncImage(url: URL(string: url)) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFill()
                            } else {
                                Color.secondary.opacity(0.15)
                            }
                        }
                        .aspectRatio(3 / 4, contentMode: .fit)
                        .clipped()
                        .cornerRadius(10)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: - 加载与播放

    private func loadDetail() async {
        guard !isLoading else { return }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        var loaded: ExtDetail?
        if config.kind == .helloav {
            loaded = await ExtAPI.fetchHelloAvDetail(
                config: config, rawId: item.rawId, fallback: item)
            if loaded == nil { loaded = await loadDetailViaWebView() }
        } else if config.useWebViewExtract || config.detailWebView {
            loaded = await loadDetailViaWebView()
            if loaded == nil, !config.useWebViewExtract {
                loaded = await loadDetailDirect()
            }
        } else {
            loaded = await loadDetailDirect()
            // 直连详情失败自动切 WKWebView 提取（iOS 原生结构回退链）。
            if loaded == nil { loaded = await loadDetailViaWebView() }
        }
        // 多源列表恒含原网站播放源地址：原站详情页本身作为最后原站源，
        // 原生流加载不了时可切换解析原站源播放（仍走 AVPlayer）。
        if var detail = loaded,
           !detail.sources.contains(where: { $0.embedUrl == detailUrl }) {
            detail.sources.append(
                StreamSource(name: "原站页面源", embedUrl: detailUrl))
            loaded = detail
        }

        guard let loadedDetail = loaded else {
            AppLog.error("Detail", "详情加载失败 \(detailUrl)")
            errorMessage = "详情加载失败，可切换网页版浏览"
            return
        }
        detail = loadedDetail
        if let stream = loadedDetail.stream, !stream.isEmpty {
            streamReferer = loadedDetail.streamReferer.isEmpty
                ? detailUrl : loadedDetail.streamReferer
            streamURL = stream
        } else if let first = loadedDetail.sources.first {
            await playSource(first)
        } else {
            await crossSourceFallback()
        }
    }

    private func loadDetailDirect() async -> ExtDetail? {
        guard let html = await ExtAPI.fetch(detailUrl) else { return nil }
        switch config.kind {
        case .aplovesoon:
            return ExtAPI.parseAplovesoonDetail(html: html, fallback: item)
        case .hohoj:
            return await ExtAPI.parseHohojDetail(
                html: html, fallback: item, baseUrl: config.baseUrl)
        default:
            return await ExtAPI.parseGenericDetail(
                html: html, fallback: item, config: config, detailUrl: detailUrl)
        }
    }

    private func loadDetailViaWebView() async -> ExtDetail? {
        guard let json = await WebExtractor.shared.extract(
            url: detailUrl, js: WebExtractJS.detail, stableCount: false),
              let data = json.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else { return nil }
        let streams = (obj["streams"] as? [String] ?? [])
            .filter { !ExtAPI.isPreviewOrAdStream($0) }
        let magnets: [MagnetItem] = (obj["magnets"] as? [[String: Any]] ?? []).compactMap {
            guard let uri = $0["uri"] as? String, !uri.isEmpty else { return nil }
            return MagnetItem(
                name: $0["name"] as? String ?? String(uri.prefix(60)),
                uri: uri, meta: $0["meta"] as? String ?? "")
        }
        let sources: [StreamSource] = (obj["sources"] as? [[String: Any]] ?? []).compactMap {
            guard let embed = $0["embed"] as? String, embed.hasPrefix("http") else { return nil }
            return StreamSource(name: $0["name"] as? String ?? "播放源", embedUrl: embed)
        }
        let title = (obj["title"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? item.title
        let cover = (obj["cover"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? item.coverURL
        return ExtDetail(
            title: title, cover: cover, stream: streams.first,
            streamReferer: detailUrl,
            infoText: obj["info"] as? String ?? "",
            genres: obj["genres"] as? [String] ?? [],
            magnets: magnets, sources: sources)
    }

    private func playSource(_ source: StreamSource) async {
        currentSource = source
        triedSources.insert(source.embedUrl)
        statusText = "正在解析播放源 \(source.name)…"
        if let (stream, referer) = await ExtAPI.resolveEmbedStream(
            embedUrl: source.embedUrl, referer: detailUrl) {
            streamReferer = referer
            streamURL = stream
            statusText = nil
        } else {
            await handlePlaybackFailure()
        }
    }

    /// 播放失败自动换源 -> 跨源 -> 才提示。
    private func handlePlaybackFailure() async {
        streamURL = nil
        if let sources = detail?.sources,
           let next = sources.first(where: { !triedSources.contains($0.embedUrl) }) {
            statusText = "播放失败，自动切换播放源…"
            await playSource(next)
            return
        }
        await crossSourceFallback()
    }

    private func crossSourceFallback() async {
        guard let code = ExtAPI.extractCode(detail?.title ?? item.title) else {
            errorMessage = "暂无可播放源，可切换网页版打开"
            return
        }
        statusText = "本站无可播放流，正在跨源查找完整版…"
        if let (siteName, stream, referer) = await ExtAPI.crossSourceStream(
            code: code, excludeSiteId: config.siteId) {
            statusText = "已通过 \(siteName) 播放"
            streamReferer = referer
            streamURL = stream
        } else {
            statusText = nil
            errorMessage = "暂无可播放源，可切换网页版打开"
        }
    }
}

/// 写真全屏查看器（滑动/页码）。
struct GalleryView: View {
    let images: [String]
    let initialIndex: Int

    @Environment(\.dismiss) private var dismiss
    @State private var index: Int

    init(images: [String], initialIndex: Int) {
        self.images = images
        self.initialIndex = initialIndex
        _index = State(initialValue: initialIndex)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            TabView(selection: $index) {
                ForEach(Array(images.enumerated()), id: \.offset) { offset, url in
                    AsyncImage(url: URL(string: url)) { phase in
                        if let image = phase.image {
                            image.resizable().scaledToFit()
                        } else {
                            ProgressView().tint(.white)
                        }
                    }
                    .tag(offset)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            VStack {
                HStack {
                    Spacer()
                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.title2)
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
                Spacer()
                Text("\(index + 1) / \(images.count)")
                    .font(.footnote)
                    .foregroundColor(.white.opacity(0.8))
            }
            .padding()
        }
    }
}
