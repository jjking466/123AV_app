import SwiftUI

/// 列表/网格视图模式（安卓 HomeScreen ViewMode 切换）。
enum VideoViewMode {
    case list, grid
}

/// 通用视频列表状态：栏目、分类、搜索共用。分页与安卓一致（上一页/下一页）。
@MainActor
final class VideoListViewModel: ObservableObject {
    @Published private(set) var videos: [VideoItem] = []
    @Published private(set) var isLoading = false
    @Published private(set) var errorMessage: String?
    @Published private(set) var page = 1
    @Published private(set) var totalPages = 1

    let path: String
    private var hasLoaded = false

    init(path: String) {
        self.path = path
    }

    func loadIfNeeded() async {
        guard !hasLoaded else { return }
        await load(page: 1)
    }

    func refresh() async {
        await load(page: page)
    }

    func goToPage(_ target: Int) async {
        guard target >= 1, target <= totalPages, target != page else { return }
        await load(page: target)
    }

    /// WebView 回退提取 123AV 列表，成功写入状态并返回 true。
    private func loadViaWebView(page targetPage: Int) async -> Bool {
        let url = SiteAPI.shared.listURL(path: path, page: targetPage).absoluteString
        guard let json = await WebExtractor.shared.extract(
            url: url, js: WebExtractJS.main123List),
              let data = json.data(using: .utf8),
              let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let items = obj["items"] as? [[String: Any]], !items.isEmpty
        else { return false }
        let list: [VideoItem] = items.compactMap { entry in
            guard let code = entry["code"] as? String, !code.isEmpty else { return nil }
            let thumb = entry["thumb"] as? String
            return VideoItem(
                id: code,
                title: (entry["title"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? code,
                duration: entry["duration"] as? String ?? "",
                coverURL: (thumb?.isEmpty == false) ? thumb : nil)
        }
        guard !list.isEmpty else { return false }
        page = targetPage
        totalPages = max((obj["maxPage"] as? NSNumber)?.intValue ?? targetPage, targetPage)
        videos = list
        hasLoaded = true
        errorMessage = nil
        return true
    }

    private func load(page targetPage: Int) async {
        guard !isLoading else { return }
        isLoading = true
        defer { isLoading = false }
        do {
            let result = try await SiteAPI.shared.fetchList(
                path: path, page: targetPage)
            if result.videos.isEmpty, await loadViaWebView(page: targetPage) {
                return
            }
            page = result.pagination.currentPage
            totalPages = max(result.pagination.totalPages, page)
            videos = result.videos
            hasLoaded = true
            errorMessage = videos.isEmpty ? "暂无视频数据" : nil
        } catch {
            // 直连失败自动切 WKWebView 提取（过验证/Cookie），再失败才提示。
            if await loadViaWebView(page: targetPage) { return }
            if videos.isEmpty {
                errorMessage = (error as? LocalizedError)?.errorDescription
                    ?? "加载失败，请检查网络后重试"
            }
        }
    }
}

/// 视频列表（安卓 VideoListContent/VideoGridContent）：
/// 列表单列大卡 / 网格双列，封面固定高度，底部玻璃分页条，下拉刷新。
struct VideoGridView: View {
    @StateObject private var viewModel: VideoListViewModel
    var viewMode: VideoViewMode = .grid
    /// 底栏悬浮时预留底部空间（根页传 96，推入页传 24）。
    var bottomPadding: CGFloat = 96

    init(path: String, viewMode: VideoViewMode = .grid,
         bottomPadding: CGFloat = 96) {
        _viewModel = StateObject(wrappedValue: VideoListViewModel(path: path))
        self.viewMode = viewMode
        self.bottomPadding = bottomPadding
    }

    var body: some View {
        ScrollView {
            if viewModel.isLoading && viewModel.videos.isEmpty {
                AndroidLoadingSkeleton()
            } else if viewModel.videos.isEmpty {
                AndroidEmptyState(
                    title: viewModel.errorMessage ?? "暂无视频数据",
                    retryTitle: "重试") {
                        Task { await viewModel.refresh() }
                    }
            } else {
                content
                PaginationBar(
                    page: viewModel.page,
                    totalPages: viewModel.totalPages,
                    isLoading: viewModel.isLoading,
                    onPrevious: {
                        Task { await viewModel.goToPage(viewModel.page - 1) }
                    },
                    onNext: {
                        Task { await viewModel.goToPage(viewModel.page + 1) }
                    })
                    .padding(.horizontal, 16)
            }
            Spacer().frame(height: bottomPadding)
        }
        .overlay(alignment: .top) {
            if viewModel.isLoading && !viewModel.videos.isEmpty {
                ProgressView()
                    .tint(GlassPalette.accent)
                    .padding(8)
                    .glassCapsule()
                    .padding(.top, 6)
            }
        }
        .glassPageBackground()
        .refreshable { await viewModel.refresh() }
        .task { await viewModel.loadIfNeeded() }
    }

    @ViewBuilder
    private var content: some View {
        switch viewMode {
        case .list:
            LazyVStack(spacing: 16) {
                ForEach(viewModel.videos) { item in
                    NavigationLink(destination: VideoDetailView(item: item)) {
                        VideoListCardView(item: item)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 16)
        case .grid:
            LazyVGrid(
                columns: [GridItem(.flexible(), spacing: 12),
                          GridItem(.flexible(), spacing: 12)],
                spacing: 12
            ) {
                ForEach(viewModel.videos) { item in
                    NavigationLink(destination: VideoDetailView(item: item)) {
                        VideoCardView(item: item)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 16)
        }
    }
}

/// 网格卡片（安卓 VideoCardGridItem）：固定封面高度 112 + 标题 2 行。
struct VideoCardView: View {
    let item: VideoItem

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FixedCoverView(coverURL: item.coverURL, duration: item.duration)
                .clipShape(UnevenRoundedRectangle(
                    topLeadingRadius: 12, bottomLeadingRadius: 0,
                    bottomTrailingRadius: 0, topTrailingRadius: 12))
            VStack(alignment: .leading, spacing: 4) {
                Text(item.title)
                    .font(.system(size: 13, weight: .medium))
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if !item.views.isEmpty {
                    Text(item.views)
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .glassCard(cornerRadius: 20)
    }
}

/// 列表大卡（安卓 VideoItem）：封面固定高度 200 + 标题。
struct VideoListCardView: View {
    let item: VideoItem

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            FixedCoverView(coverURL: item.coverURL, duration: item.duration,
                           height: 200)
                .clipShape(UnevenRoundedRectangle(
                    topLeadingRadius: 16, bottomLeadingRadius: 0,
                    bottomTrailingRadius: 0, topTrailingRadius: 16))
            VStack(alignment: .leading, spacing: 4) {
                Text(item.title)
                    .font(.system(size: 15, weight: .semibold))
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                if !item.views.isEmpty {
                    Text(item.views)
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .glassCard(cornerRadius: 20)
    }
}
