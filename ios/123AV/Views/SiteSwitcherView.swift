import SwiftUI

/// 站点切换大卡片网格（3 列，长按置顶/隐藏，选中高亮跟随全局背景+对勾）。
struct SiteSwitcherView: View {
    @EnvironmentObject private var siteStore: SiteStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ScrollView {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: 3),
                      spacing: 12) {
                ForEach(siteStore.visibleSites) { site in
                    siteCard(site)
                }
            }
            .padding(16)
            Text("共 \(SiteCatalog.all.count) 个站点，长按可置顶/隐藏")
                .font(.footnote)
                .foregroundColor(.secondary)
                .padding(.bottom, 24)
        }
        .glassPageBackground()
        .navigationTitle("切换站点")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func siteCard(_ site: ExtSiteConfig) -> some View {
        let selected = siteStore.selectedSiteId == site.siteId
        return Button {
            siteStore.selectedSiteId = site.siteId
            dismiss()
        } label: {
            ZStack(alignment: .topTrailing) {
                VStack(spacing: 6) {
                    Text(site.titleMain)
                        .font(.headline)
                        .lineLimit(1)
                    Text(site.titleAccent)
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                    if siteStore.pinned.contains(site.siteId) {
                        Image(systemName: "pin.fill")
                            .font(.caption2)
                            .foregroundColor(.accentColor)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 18)
                .background {
                    if selected {
                        // 选中高亮渲染当前全局背景（自定义图片/流动颜色）
                        AppBackgroundView()
                            .clipShape(RoundedRectangle(cornerRadius: 20))
                            .overlay(RoundedRectangle(cornerRadius: 20)
                                .stroke(Color.accentColor, lineWidth: 2))
                    }
                }
                .glassCard(cornerRadius: 20)
                if selected {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundColor(.accentColor)
                        .padding(6)
                }
            }
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button {
                siteStore.togglePinned(site.siteId)
            } label: {
                Label(siteStore.pinned.contains(site.siteId) ? "取消置顶" : "置顶",
                      systemImage: "pin")
            }
            Button(role: .destructive) {
                siteStore.toggleHidden(site.siteId)
            } label: {
                Label("隐藏站点", systemImage: "eye.slash")
            }
        }
    }
}

/// 开屏海报墙：123AV 周榜封面池随机抽取拼墙 + 标题，短暂展示后进入。
struct SplashView: View {
    @State private var covers: [String] = []

    var body: some View {
        ZStack {
            AppBackgroundView()
            if !covers.isEmpty {
                GeometryReader { geo in
                    let columns = 4
                    let cellWidth = geo.size.width / CGFloat(columns)
                    LazyVGrid(
                        columns: Array(repeating: GridItem(.fixed(cellWidth), spacing: 2),
                                       count: columns),
                        spacing: 2
                    ) {
                        ForEach(Array(covers.enumerated()), id: \.offset) { _, url in
                            AsyncImage(url: URL(string: url)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.2)
                                }
                            }
                            .frame(width: cellWidth, height: cellWidth * 1.4)
                            .clipped()
                        }
                    }
                    .opacity(0.55)
                }
                .ignoresSafeArea()
            }
            VStack(spacing: 10) {
                Image(systemName: "play.circle.fill")
                    .font(.system(size: 64))
                    .foregroundColor(.accentColor)
                Text("123AV")
                    .font(.largeTitle)
                    .fontWeight(.bold)
                Text("34 个站点 · 液态玻璃")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }
            .padding(28)
            .glassCard(cornerRadius: 28)
        }
        .task {
            if let page = try? await SiteAPI.shared.fetchList(path: "all?sort=week", page: 1) {
                covers = page.videos.compactMap { $0.coverURL }.shuffled().prefix(24).map { $0 }
            }
        }
    }
}
