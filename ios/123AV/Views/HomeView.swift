import SwiftUI

/// 首页（安卓 HomeScreen/ExternalSiteScreen 布局）：顶部图标+双色站名+实时时钟，
/// 右侧搜索/视图切换玻璃圆钮；站点切换入口在标题旁。
struct HomeView: View {
    @EnvironmentObject private var siteStore: SiteStore
    @State private var showSiteSwitcher = false
    @State private var showSearch = false
    @State private var viewMode: VideoViewMode = .grid

    var body: some View {
        VStack(spacing: 0) {
            AndroidHeader(
                titleMain: siteStore.current.titleMain,
                titleAccent: siteStore.current.titleAccent
            ) {
                HStack(spacing: 10) {
                    GlassIconButton(systemImage: "square.grid.3x3.fill",
                                    label: "切换站点") {
                        showSiteSwitcher = true
                    }
                    GlassIconButton(systemImage: "magnifyingglass",
                                    label: "搜索") {
                        if siteStore.current.kind == .main123 {
                            showSearch = true
                        } else {
                            NotificationCenter.default.post(
                                name: .openSiteSearch, object: nil)
                        }
                    }
                    if siteStore.current.kind == .main123 {
                        GlassIconButton(
                            systemImage: viewMode == .list
                                ? "list.bullet" : "square.grid.2x2.fill",
                            label: "切换视图") {
                                viewMode = viewMode == .list ? .grid : .list
                            }
                    }
                }
            }
            if siteStore.current.kind == .main123 {
                Main123HomeView(viewMode: viewMode)
            } else {
                ExtSiteView(config: siteStore.current)
                    .id(siteStore.selectedSiteId)
            }
        }
        .glassPageBackground()
        .sheet(isPresented: $showSiteSwitcher) {
            NavigationStack {
                SiteSwitcherView()
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { showSiteSwitcher = false }
                        }
                    }
            }
        }
        .sheet(isPresented: $showSearch) {
            NavigationStack {
                SearchView()
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("关闭") { showSearch = false }
                        }
                    }
            }
        }
    }
}

/// 123AV 主站首页：栏目 chips（全部为默认，图标与安卓 CategoryTabs 一致）。
struct Main123HomeView: View {
    var viewMode: VideoViewMode = .grid

    private struct Channel {
        var title: String
        var path: String
        var icon: String
    }

    private let channels: [Channel] = [
        Channel(title: "全部", path: "all", icon: "star.fill"),
        Channel(title: "新发布", path: "new", icon: "star.fill"),
        Channel(title: "最近更新", path: "recent", icon: "arrow.clockwise"),
        Channel(title: "正在观看", path: "hot", icon: "play.fill"),
        Channel(title: "未审查", path: "uncensored", icon: "exclamationmark.triangle.fill")
    ]

    @State private var selectedTitle = "全部"

    private var selectedPath: String {
        channels.first { $0.title == selectedTitle }?.path ?? "all"
    }

    var body: some View {
        VStack(spacing: 0) {
            CategoryChipsRow(
                items: channels.map {
                    CategoryChipsRow.Item(name: $0.title, icon: $0.icon)
                },
                selected: $selectedTitle)
            VideoGridView(path: selectedPath, viewMode: viewMode)
                .id(selectedPath)
        }
    }
}

/// 搜索页（安卓 SearchDialog）：关键词 + 搜索历史（无上限，可删除/清空）。
struct SearchView: View {
    @EnvironmentObject private var searchHistory: SearchHistoryStore
    @State private var query = ""
    @State private var submittedQuery = ""

    var body: some View {
        Group {
            if submittedQuery.isEmpty {
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        if searchHistory.items.isEmpty {
                            AndroidEmptyState(
                                title: "输入关键词开始搜索",
                                subtitle: "支持番号、标题、演员名")
                        } else {
                            HStack {
                                Text("搜索历史")
                                    .font(.headline)
                                Spacer()
                                Button("清空") { searchHistory.clear() }
                                    .font(.footnote)
                            }
                            LazyVGrid(
                                columns: [GridItem(.adaptive(minimum: 90), spacing: 10)],
                                spacing: 10
                            ) {
                                ForEach(searchHistory.items, id: \.self) { keyword in
                                    Button(keyword) {
                                        query = keyword
                                        submit(keyword)
                                    }
                                    .font(.subheadline)
                                    .lineLimit(1)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .glassCapsule(interactive: true)
                                    .contextMenu {
                                        Button(role: .destructive) {
                                            searchHistory.remove(keyword)
                                        } label: {
                                            Label("删除", systemImage: "trash")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .padding(16)
                }
            } else {
                VideoGridView(path: searchPath(for: submittedQuery),
                              bottomPadding: 24)
                    .id(submittedQuery)
            }
        }
        .glassPageBackground()
        .navigationTitle("搜索")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, prompt: "搜索视频")
        .onSubmit(of: .search) { submit(query) }
        .onChange(of: query) { newValue in
            if newValue.isEmpty { submittedQuery = "" }
        }
    }

    private func submit(_ text: String) {
        let keyword = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !keyword.isEmpty else { return }
        searchHistory.add(keyword)
        submittedQuery = keyword
    }

    private func searchPath(for keyword: String) -> String {
        "search?keyword=\(ExtAPI.encodeQuery(keyword))"
    }
}
