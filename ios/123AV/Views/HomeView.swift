import SwiftUI

/// 首页：当前站点列表。123AV 栏目（全部默认）/ MissAV 与外部站原生页。
/// 顶部站点切换入口与搜索（带搜索历史）。
struct HomeView: View {
    @EnvironmentObject private var siteStore: SiteStore
    @State private var showSiteSwitcher = false

    var body: some View {
        Group {
            if siteStore.current.kind == .main123 {
                Main123HomeView()
            } else {
                ExtSiteView(config: siteStore.current)
                    .id(siteStore.selectedSiteId)
            }
        }
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button {
                    showSiteSwitcher = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "square.grid.3x3")
                        Text(siteStore.current.displayName)
                            .font(.subheadline)
                            .fontWeight(.semibold)
                    }
                }
                .accessibilityLabel("切换站点")
            }
        }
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
    }
}

/// 123AV 主站首页：栏目 chips（全部为默认，与安卓 v1.1.1 起一致）。
struct Main123HomeView: View {
    private struct Channel: Identifiable {
        var title: String
        var path: String
        var id: String { path }
    }

    private let channels: [Channel] = [
        Channel(title: "全部", path: "all"),
        Channel(title: "新发布", path: "new"),
        Channel(title: "最近更新", path: "recent"),
        Channel(title: "正在观看", path: "hot"),
        Channel(title: "未审查", path: "uncensored")
    ]

    @State private var selectedPath = "all"

    var body: some View {
        VStack(spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                GlassGroup(spacing: 16) {
                    HStack(spacing: 10) {
                        ForEach(channels) { channel in
                            Button(channel.title) {
                                selectedPath = channel.path
                            }
                            .font(.subheadline)
                            .fontWeight(selectedPath == channel.path ? .semibold : .regular)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 9)
                            .foregroundColor(selectedPath == channel.path ? .white : .primary)
                            .glassCapsule(
                                tint: selectedPath == channel.path ? Color.accentColor : nil,
                                interactive: true)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                }
            }
            VideoGridView(path: selectedPath)
                .id(selectedPath)
        }
        .glassPageBackground()
        .navigationTitle("123AV")
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                NavigationLink(destination: SearchView()) {
                    Image(systemName: "magnifyingglass")
                }
                .accessibilityLabel("搜索")
            }
        }
    }
}

/// 搜索页：关键词 + 搜索历史（无上限，可删除/清空）。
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
                            VStack(spacing: 12) {
                                Image(systemName: "magnifyingglass")
                                    .font(.system(size: 40))
                                    .foregroundColor(.secondary)
                                Text("输入关键词开始搜索")
                                    .foregroundColor(.secondary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 60)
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
                VideoGridView(path: searchPath(for: submittedQuery))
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
