import SwiftUI

/// 其他页：导航菜单分组 + 集合入口（类别/女演员/制作商/系列）。
/// iOS 26 Liquid Glass 玻璃卡片列表，低版本毛玻璃回退。
struct BrowseView: View {
    @EnvironmentObject private var siteStore: SiteStore
    @State private var sections: [MenuSection] = []
    @State private var isLoading = false
    @State private var errorMessage: String?

    /// 集合索引页（点进去是条目列表而非视频列表）。
    private let collections: [MenuItem] = [
        MenuItem(title: "类别", href: "genres"),
        MenuItem(title: "女演员", href: "actresses"),
        MenuItem(title: "制作商", href: "makers"),
        MenuItem(title: "系列", href: "series")
    ]

    var body: some View {
        VStack(spacing: 0) {
            AndroidHeader(titleMain: "其", titleAccent: "他") { EmptyView() }
            ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                if siteStore.current.kind != .main123 {
                    glassSection(title: "\(siteStore.current.displayName) 分类") {
                        ForEach(siteStore.current.categories) { cat in
                            NavigationLink {
                                ExtCategoryPage(config: siteStore.current, category: cat)
                            } label: {
                                glassRow(title: cat.name)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                glassSection(title: "123AV 集合") {
                    ForEach(collections) { entry in
                        NavigationLink {
                            IndexListView(title: entry.title, path: entry.href)
                        } label: {
                            glassRow(title: entry.title)
                        }
                        .buttonStyle(.plain)
                    }
                }

                ForEach(sections) { section in
                    glassSection(title: section.title) {
                        ForEach(section.items) { item in
                            NavigationLink {
                                destination(for: item)
                            } label: {
                                glassRow(title: item.title)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if isLoading && sections.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                        .padding(.top, 40)
                } else if let errorMessage = errorMessage, sections.isEmpty {
                    VStack(spacing: 12) {
                        Text(errorMessage)
                            .foregroundColor(.secondary)
                        Button("重试") {
                            Task { await load() }
                        }
                        .glassButton(prominent: true)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 40)
                }
            }
            .padding(16)
            Spacer().frame(height: 96)
            }
        }
        .glassPageBackground()
        .navigationTitle("其他")
        .refreshable {
            await load()
        }
        .task {
            if sections.isEmpty {
                await load()
            }
        }
    }

    /// 玻璃分组卡：标题 + 行列表。
    private func glassSection<Content: View>(
        title: String,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title)
                .font(.headline)
                .padding(.leading, 4)
            VStack(spacing: 0) {
                content()
            }
            .padding(.vertical, 6)
            .glassCard(cornerRadius: 24)
        }
    }

    private func glassRow(title: String) -> some View {
        HStack {
            Text(title)
                .foregroundColor(.primary)
            Spacer()
            Image(systemName: "chevron.right")
                .font(.footnote)
                .foregroundColor(.secondary)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }

    /// 索引页 href（/cn/genres 等）进条目列表，其余进视频列表。
    @ViewBuilder
    private func destination(for item: MenuItem) -> some View {
        let indexSuffixes = ["/genres", "/actresses", "/makers", "/series"]
        if indexSuffixes.contains(where: { item.href.hasSuffix($0) }) {
            IndexListView(title: item.title, path: item.href)
        } else {
            VideoGridView(path: item.href, bottomPadding: 24)
                .navigationTitle(item.title)
                .navigationBarTitleDisplayMode(.inline)
        }
    }

    private func load() async {
        guard !isLoading else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            sections = try await SiteAPI.shared.fetchNavigation()
            errorMessage = sections.isEmpty ? "没有获取到菜单，请重试" : nil
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? "加载失败，请重试"
        }
    }
}

/// 索引条目列表（类别/制作商/系列/女演员），点进对应视频列表。
struct IndexListView: View {
    let title: String
    let path: String

    @State private var items: [IndexItem] = []
    @State private var isLoading = false
    @State private var errorMessage: String?

    var body: some View {
        Group {
            if isLoading && items.isEmpty {
                ProgressView("加载中…")
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if items.isEmpty {
                VStack(spacing: 12) {
                    Text(errorMessage ?? "暂无数据")
                        .foregroundColor(.secondary)
                    Button("重试") {
                        Task { await load() }
                    }
                    .glassButton(prominent: true)
                }
                .padding(32)
                .glassCard(cornerRadius: 28)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVStack(spacing: 10) {
                        ForEach(items) { item in
                            NavigationLink {
                                VideoGridView(path: item.href, bottomPadding: 24)
                                    .navigationTitle(item.name)
                                    .navigationBarTitleDisplayMode(.inline)
                            } label: {
                                HStack {
                                    Text(item.name)
                                        .foregroundColor(.primary)
                                    Spacer()
                                    if !item.count.isEmpty {
                                        Text(item.count)
                                            .font(.footnote)
                                            .foregroundColor(.secondary)
                                    }
                                    Image(systemName: "chevron.right")
                                        .font(.footnote)
                                        .foregroundColor(.secondary)
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 13)
                                .glassCard(cornerRadius: 18)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(16)
                }
            }
        }
        .glassPageBackground()
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if items.isEmpty {
                await load()
            }
        }
    }

    private func load() async {
        guard !isLoading else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            items = try await SiteAPI.shared.fetchIndex(path: path)
            errorMessage = items.isEmpty ? "暂无数据" : nil
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? "加载失败，请重试"
        }
    }
}

/// 外部站分类页（其他页点入，复用 ExtSiteView 并预选分类）。
struct ExtCategoryPage: View {
    let config: ExtSiteConfig
    let category: ExtCategory

    var body: some View {
        ExtSiteView(config: config, initialCategory: category)
    }
}
