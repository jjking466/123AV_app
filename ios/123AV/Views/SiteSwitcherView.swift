import SwiftUI

/// 站点切换（安卓 SiteSelectionCard）：玻璃大卡内 3×3 分页网格，
/// 长按置顶/隐藏，选中高亮渲染全局背景 + 粉色描边 + 对勾，
/// 页码圆点与左右箭头，隐藏站点可展开。
struct SiteSwitcherView: View {
    @EnvironmentObject private var siteStore: SiteStore
    @Environment(\.dismiss) private var dismiss
    @State private var pageIndex = 0
    @State private var showHidden = false

    private var orderedSites: [ExtSiteConfig] {
        let all = SiteCatalog.all
        let visible = all.filter {
            showHidden || !siteStore.hidden.contains($0.siteId)
                || $0.siteId == siteStore.selectedSiteId
        }
        return visible.filter { siteStore.pinned.contains($0.siteId) }
            + visible.filter { !siteStore.pinned.contains($0.siteId) }
    }

    private var pages: [[ExtSiteConfig]] {
        let chunked = stride(from: 0, to: orderedSites.count, by: 9).map {
            Array(orderedSites[$0..<min($0 + 9, orderedSites.count)])
        }
        return chunked.isEmpty ? [[]] : chunked
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                header
                TabView(selection: $pageIndex) {
                    ForEach(Array(pages.enumerated()), id: \.offset) { index, sites in
                        pageGrid(sites)
                            .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .frame(height: 3 * 104 + 2 * 10)
                if pages.count > 1 {
                    pagerControls
                }
                if !siteStore.hidden.isEmpty {
                    Button(showHidden
                           ? "收起隐藏站点"
                           : "显示隐藏站点（\(siteStore.hidden.count)）") {
                        showHidden.toggle()
                        pageIndex = 0
                    }
                    .font(.subheadline)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .foregroundColor(showHidden ? .white : .primary)
                    .glassCapsule(
                        tint: showHidden ? GlassPalette.accent : nil,
                        interactive: true)
                }
            }
            .padding(16)
            .glassCard(cornerRadius: 24)
            .padding(16)
        }
        .glassPageBackground()
        .navigationTitle("切换站点")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("切换站点")
                    .font(.title2)
                    .fontWeight(.bold)
                Text("点击切换 · 长按置顶或隐藏")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }
            Spacer()
            Text("\(SiteCatalog.all.count) 个站点")
                .font(.system(size: 14, weight: .medium))
                .foregroundColor(.white)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .glassCapsule(tint: GlassPalette.accent)
        }
    }

    private func pageGrid(_ sites: [ExtSiteConfig]) -> some View {
        VStack(spacing: 10) {
            ForEach(0..<3, id: \.self) { row in
                HStack(spacing: 10) {
                    ForEach(0..<3, id: \.self) { col in
                        let index = row * 3 + col
                        if index < sites.count {
                            siteCard(sites[index])
                        } else {
                            Spacer().frame(maxWidth: .infinity)
                        }
                    }
                }
            }
        }
    }

    private var pagerControls: some View {
        HStack(spacing: 6) {
            Button {
                withAnimation { pageIndex = max(pageIndex - 1, 0) }
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 18, weight: .semibold))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("上一页")
            ForEach(pages.indices, id: \.self) { i in
                Circle()
                    .fill(i == pageIndex
                          ? GlassPalette.accent
                          : Color.secondary.opacity(0.35))
                    .frame(width: i == pageIndex ? 9 : 7,
                           height: i == pageIndex ? 9 : 7)
                    .padding(.horizontal, 3)
            }
            Button {
                withAnimation {
                    pageIndex = min(pageIndex + 1, pages.count - 1)
                }
            } label: {
                Image(systemName: "chevron.right")
                    .font(.system(size: 18, weight: .semibold))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("下一页")
        }
        .frame(maxWidth: .infinity)
    }

    private func siteCard(_ site: ExtSiteConfig) -> some View {
        let selected = siteStore.selectedSiteId == site.siteId
        let pinned = siteStore.pinned.contains(site.siteId)
        let hiddenSite = siteStore.hidden.contains(site.siteId)
        let badges = [
            pinned ? "置顶" : nil,
            hiddenSite ? "已隐藏" : nil,
            site.siteId == "123av_com" ? "默认" : nil
        ].compactMap { $0 }.joined(separator: " · ")
        return Button {
            siteStore.selectedSiteId = site.siteId
            dismiss()
        } label: {
            ZStack(alignment: .topTrailing) {
                if selected {
                    // 选中高亮背景 = 当前全局背景 + 粉色罩 + 底部渐变
                    AppBackgroundView()
                        .clipShape(RoundedRectangle(cornerRadius: 20))
                    RoundedRectangle(cornerRadius: 20)
                        .fill(GlassPalette.accent.opacity(0.42))
                    RoundedRectangle(cornerRadius: 20)
                        .fill(LinearGradient(
                            colors: [.clear, .black.opacity(0.38)],
                            startPoint: .top, endPoint: .bottom))
                }
                VStack(spacing: 6) {
                    ZStack {
                        Circle()
                            .fill(.ultraThinMaterial)
                            .frame(width: 44, height: 44)
                        Text(String(site.displayName.prefix(1)))
                            .font(.headline)
                            .fontWeight(.bold)
                            .foregroundColor(GlassPalette.accentDeep)
                        AsyncImage(url: URL(string: site.baseUrl + "/favicon.ico")) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFit()
                            }
                        }
                        .frame(width: 30, height: 30)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    Text(site.displayName)
                        .font(.system(size: 14,
                                      weight: selected ? .bold : .medium))
                        .foregroundColor(selected ? .white : .primary)
                        .lineLimit(1)
                    if !badges.isEmpty {
                        Text(badges)
                            .font(.caption2)
                            .foregroundColor(selected
                                             ? .white.opacity(0.9) : .secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity)
                .frame(height: 104)
                .padding(.horizontal, 10)
                if selected {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundColor(.white)
                        .padding(6)
                }
            }
            .frame(height: 104)
            .background {
                if !selected {
                    RoundedRectangle(cornerRadius: 20)
                        .fill(.ultraThinMaterial)
                }
            }
            .overlay(
                RoundedRectangle(cornerRadius: 20)
                    .stroke(selected ? GlassPalette.accent
                            : Color.white.opacity(0.25),
                            lineWidth: selected ? 2.5 : 0.5))
            .clipShape(RoundedRectangle(cornerRadius: 20))
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button {
                siteStore.togglePinned(site.siteId)
            } label: {
                Label(pinned ? "取消置顶" : "置顶", systemImage: "pin")
            }
            Button(role: .destructive) {
                siteStore.toggleHidden(site.siteId)
            } label: {
                Label(hiddenSite ? "取消隐藏" : "隐藏站点",
                      systemImage: "eye.slash")
            }
        }
    }
}
