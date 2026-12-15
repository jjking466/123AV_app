import SwiftUI

/// 通用视频列表状态：栏目、分类、搜索共用。
@MainActor
final class VideoListViewModel: ObservableObject {
    @Published private(set) var videos: [VideoItem] = []
    @Published private(set) var isLoading = false
    @Published private(set) var isLoadingMore = false
    @Published private(set) var errorMessage: String?

    let path: String
    private var page = 1
    private var totalPages = 1
    private var hasLoaded = false

    init(path: String) {
        self.path = path
    }

    var hasNextPage: Bool { page < totalPages }

    func loadIfNeeded() async {
        guard !hasLoaded else { return }
        await load(reset: true)
    }

    func load(reset: Bool) async {
        if reset {
            guard !isLoading else { return }
            isLoading = true
            page = 1
        } else {
            guard !isLoading, !isLoadingMore, hasNextPage else { return }
            isLoadingMore = true
        }
        defer {
            isLoading = false
            isLoadingMore = false
        }

        do {
            let targetPage = reset ? 1 : page + 1
            let result = try await SiteAPI.shared.fetchList(path: path, page: targetPage)
            page = result.pagination.currentPage
            totalPages = result.pagination.totalPages
            if reset {
                videos = result.videos
            } else {
                let known = Set(videos.map { $0.id })
                videos.append(contentsOf: result.videos.filter { !known.contains($0.id) })
            }
            hasLoaded = true
            errorMessage = videos.isEmpty ? "暂无视频数据，下拉刷新重新加载" : nil
        } catch {
            if videos.isEmpty {
                errorMessage = (error as? LocalizedError)?.errorDescription
                    ?? "加载失败，请检查网络后重试"
            }
        }
    }

    /// 滚动到接近末尾时自动加载下一页。
    func loadMoreIfNeeded(current item: VideoItem) {
        guard hasNextPage, !isLoading, !isLoadingMore else { return }
        guard let index = videos.firstIndex(where: { $0.id == item.id }),
              index >= videos.count - 4 else { return }
        Task { await load(reset: false) }
    }
}

/// 视频网格（封面/标题/时长），支持下拉刷新与上拉分页。
struct VideoGridView: View {
    @StateObject private var viewModel: VideoListViewModel

    init(path: String) {
        _viewModel = StateObject(wrappedValue: VideoListViewModel(path: path))
    }

    private let columns = [GridItem(.adaptive(minimum: 160), spacing: 12)]

    var body: some View {
        ScrollView {
            if viewModel.isLoading && viewModel.videos.isEmpty {
                ProgressView("加载中…")
                    .frame(maxWidth: .infinity)
                    .padding(.top, 80)
            } else if viewModel.videos.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "play.rectangle")
                        .font(.system(size: 44))
                        .foregroundColor(.secondary)
                    Text(viewModel.errorMessage ?? "暂无视频数据")
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                    Button("重试") {
                        Task { await viewModel.load(reset: true) }
                    }
                    .glassButton(prominent: true)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 80)
                .padding(.horizontal, 24)
            } else {
                LazyVGrid(columns: columns, spacing: 16) {
                    ForEach(viewModel.videos) { item in
                        NavigationLink(destination: VideoDetailView(item: item)) {
                            VideoCardView(item: item)
                        }
                        .buttonStyle(.plain)
                        .onAppear { viewModel.loadMoreIfNeeded(current: item) }
                    }
                }
                .padding(12)

                if viewModel.isLoadingMore {
                    ProgressView()
                        .padding(.vertical, 16)
                } else if !viewModel.hasNextPage {
                    Text("已经到底了")
                        .font(.footnote)
                        .foregroundColor(.secondary)
                        .padding(.vertical, 16)
                }
            }
        }
        .glassPageBackground()
        .refreshable {
            await viewModel.load(reset: true)
        }
        .task {
            await viewModel.loadIfNeeded()
        }
    }
}

/// 单个视频卡片。
struct VideoCardView: View {
    let item: VideoItem

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .bottomTrailing) {
                AsyncImage(url: item.coverURL.flatMap { URL(string: $0) }) { phase in
                    switch phase {
                    case .success(let image):
                        image
                            .resizable()
                            .scaledToFill()
                    default:
                        ZStack {
                            Color.secondary.opacity(0.15)
                            Image(systemName: "play.circle")
                                .font(.system(size: 32))
                                .foregroundColor(.secondary)
                        }
                    }
                }
                .aspectRatio(16 / 10, contentMode: .fit)
                .frame(maxWidth: .infinity)
                .clipped()
                .cornerRadius(14)

                if !item.duration.isEmpty {
                    Text(item.duration)
                        .font(.caption2)
                        .fontWeight(.medium)
                        .foregroundColor(.white)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .glassCapsule(tint: Color.black.opacity(0.45))
                        .padding(6)
                }
            }

            Text(item.title)
                .font(.subheadline)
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
        .glassCard(cornerRadius: 20)
    }
}
