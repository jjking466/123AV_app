import SwiftUI

/// 其他页：导航菜单分组 + 集合入口（类别/女演员/制作商/系列）。
struct BrowseView: View {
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
        List {
            Section("集合") {
                ForEach(collections) { entry in
                    NavigationLink(entry.title) {
                        IndexListView(title: entry.title, path: entry.href)
                    }
                }
            }

            ForEach(sections) { section in
                Section(section.title) {
                    ForEach(section.items) { item in
                        NavigationLink(item.title) {
                            destination(for: item)
                        }
                    }
                }
            }

            if isLoading && sections.isEmpty {
                HStack {
                    Spacer()
                    ProgressView()
                    Spacer()
                }
            } else if let errorMessage = errorMessage, sections.isEmpty {
                VStack(spacing: 10) {
                    Text(errorMessage)
                        .foregroundColor(.secondary)
                    Button("重试") {
                        Task { await load() }
                    }
                }
                .frame(maxWidth: .infinity)
            }
        }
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

    /// 索引页 href（/cn/genres 等）进条目列表，其余进视频列表。
    @ViewBuilder
    private func destination(for item: MenuItem) -> some View {
        let indexSuffixes = ["/genres", "/actresses", "/makers", "/series"]
        if indexSuffixes.contains(where: { item.href.hasSuffix($0) }) {
            IndexListView(title: item.title, path: item.href)
        } else {
            VideoGridView(path: item.href)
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
                    .buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List(items) { item in
                    NavigationLink {
                        VideoGridView(path: item.href)
                            .navigationTitle(item.name)
                            .navigationBarTitleDisplayMode(.inline)
                    } label: {
                        HStack {
                            Text(item.name)
                            Spacer()
                            if !item.count.isEmpty {
                                Text(item.count)
                                    .font(.footnote)
                                    .foregroundColor(.secondary)
                            }
                        }
                    }
                }
            }
        }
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
