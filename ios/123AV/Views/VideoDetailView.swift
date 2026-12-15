import AVFoundation
import AVKit
import SwiftUI

/// 详情 + 播放页：AVPlayer 播放直连解析的 m3u8，支持分集切换与本地收藏。
struct VideoDetailView: View {
    let item: VideoItem

    @EnvironmentObject private var favorites: FavoritesStore

    @State private var detail: VideoDetail?
    @State private var episodes: [Episode] = []
    @State private var currentEpisode: Episode?
    @State private var player: AVPlayer?
    @State private var isLoadingDetail = false
    @State private var isResolvingStream = false
    @State private var errorMessage: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                playerArea

                VStack(alignment: .leading, spacing: 12) {
                    Text(detail?.title ?? item.title)
                        .font(.headline)

                    if episodes.count > 1 {
                        episodePicker
                    }

                    if let detail = detail {
                        infoSection(detail)
                    } else if isLoadingDetail {
                        ProgressView()
                    }

                    if let errorMessage = errorMessage {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(errorMessage)
                                .foregroundColor(.red)
                            Button("重试") {
                                Task { await loadDetail() }
                            }
                            .glassButton(prominent: true)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
            }
        }
        .glassPageBackground()
        .navigationTitle("详情")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    favorites.toggle(item)
                } label: {
                    Image(systemName: favorites.contains(item) ? "heart.fill" : "heart")
                        .foregroundColor(favorites.contains(item) ? .red : .primary)
                }
                .accessibilityLabel(favorites.contains(item) ? "取消收藏" : "收藏")
            }
        }
        .task {
            if detail == nil {
                await loadDetail()
            }
        }
        .onDisappear {
            player?.pause()
        }
    }

    // MARK: - 播放器区域

    @ViewBuilder
    private var playerArea: some View {
        ZStack {
            Color.black
            if let player = player {
                VideoPlayer(player: player)
            } else {
                VStack(spacing: 10) {
                    if isResolvingStream || isLoadingDetail {
                        ProgressView()
                            .tint(.white)
                        Text("正在获取播放地址…")
                            .font(.footnote)
                            .foregroundColor(.white.opacity(0.8))
                    } else {
                        Image(systemName: "play.circle")
                            .font(.system(size: 44))
                            .foregroundColor(.white.opacity(0.8))
                    }
                }
            }
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .frame(maxWidth: .infinity)
    }

    private var episodePicker: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("视频部分")
                .font(.subheadline)
                .foregroundColor(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                GlassGroup(spacing: 16) {
                    HStack(spacing: 10) {
                        ForEach(episodes) { episode in
                            Button(episode.name.isEmpty ? "\(episode.number)" : episode.name) {
                                Task { await play(episode) }
                            }
                            .font(.subheadline)
                            .fontWeight(currentEpisode?.number == episode.number ? .semibold : .regular)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 9)
                            .foregroundColor(
                                currentEpisode?.number == episode.number ? .white : .primary
                            )
                            .glassCapsule(
                                tint: currentEpisode?.number == episode.number
                                    ? Color.accentColor : nil,
                                interactive: true
                            )
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }

    // MARK: - 信息区

    @ViewBuilder
    private func infoSection(_ detail: VideoDetail) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if !detail.duration.isEmpty {
                infoRow(label: "时长", value: detail.duration)
            }
            if !detail.releaseDate.isEmpty {
                infoRow(label: "发布日期", value: detail.releaseDate)
            }
            if !detail.code.isEmpty {
                infoRow(label: "代码", value: detail.code)
            }
            if !detail.performers.isEmpty {
                chipRow(label: "演员", chips: detail.performers)
            }
            if let maker = detail.maker {
                chipRow(label: "制作商", chips: [maker])
            }
            if let series = detail.series {
                chipRow(label: "系列", chips: [series])
            }
            if !detail.genres.isEmpty {
                chipRow(label: "类别", chips: detail.genres)
            }
            if !detail.tags.isEmpty {
                chipRow(label: "标签", chips: detail.tags)
            }
        }
        .padding(16)
        .glassCard(cornerRadius: 24)
    }

    private func infoRow(label: String, value: String) -> some View {
        HStack(spacing: 8) {
            Text(label)
                .font(.subheadline)
                .foregroundColor(.secondary)
            Text(value)
                .font(.subheadline)
        }
    }

    private func chipRow(label: String, chips: [ChipLink]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.subheadline)
                .foregroundColor(.secondary)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(chips, id: \.href) { chip in
                        NavigationLink {
                            VideoGridView(path: chip.href)
                                .navigationTitle(chip.name)
                                .navigationBarTitleDisplayMode(.inline)
                        } label: {
                            Text(chip.name)
                                .font(.footnote)
                                .padding(.horizontal, 13)
                                .padding(.vertical, 7)
                                .glassCapsule(interactive: true)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: - 加载与播放

    private func loadDetail() async {
        guard !isLoadingDetail else { return }
        isLoadingDetail = true
        errorMessage = nil
        defer { isLoadingDetail = false }
        do {
            let (loadedDetail, loadedEpisodes) = try await SiteAPI.shared.fetchDetail(
                id: item.id, fallbackTitle: item.title
            )
            detail = loadedDetail
            episodes = loadedEpisodes
            if let first = loadedEpisodes.first {
                await play(first)
            } else {
                errorMessage = "暂无可播放源"
            }
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? "加载失败，请重试"
        }
    }

    private func play(_ episode: Episode) async {
        guard !isResolvingStream else { return }
        isResolvingStream = true
        errorMessage = nil
        defer { isResolvingStream = false }
        do {
            let (streamURL, referer) = try await SiteAPI.shared.resolveStream(episode: episode)
            // m3u8 与分片必须带 Referer（embed URL）与 UA，否则返回 403。
            // 注：AVURLAssetHTTPHeaderFieldsKey 常量在当前 SDK 中不在作用域，
            // 用等价字符串键，功能不变。
            let asset = AVURLAsset(url: streamURL, options: [
                "AVURLAssetHTTPHeaderFieldsKey": [
                    "User-Agent": SiteAPI.userAgent,
                    "Referer": referer
                ]
            ])
            let playerItem = AVPlayerItem(asset: asset)
            if let player = player {
                player.replaceCurrentItem(with: playerItem)
            } else {
                player = AVPlayer(playerItem: playerItem)
            }
            currentEpisode = episode
            player?.play()
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? "播放地址获取失败"
        }
    }
}
